package io.github.aborgatin.familyapp.mcp;

import static io.github.aborgatin.familyapp.mcp.McpClients.call;
import static io.github.aborgatin.familyapp.mcp.McpClients.error;
import static io.github.aborgatin.familyapp.mcp.McpMedicalWriteToolsTest.arguments;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import io.github.aborgatin.familyapp.Browser;
import io.github.aborgatin.familyapp.EventStream;
import io.github.aborgatin.familyapp.FreshInstallation;
import io.github.aborgatin.familyapp.HttpDevice;
import io.github.aborgatin.familyapp.PostgresTestcontainer;
import io.github.aborgatin.familyapp.SyncRequests;
import io.github.aborgatin.familyapp.TestClock;
import io.github.aborgatin.familyapp.mcp.Assistants.Attempt;
import io.github.aborgatin.familyapp.medical.InMemoryFileStore;
import io.modelcontextprotocol.client.McpSyncClient;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

/**
 * {@code undo_import} (spec #167 "Medical write"; ticket #180): an Assistant import undone, within
 * 7 days, by the Member's own Assistant, keeping what was changed since or holds records from
 * outside the import. The import here is a Condition with two notes, each with an uploaded
 * Document.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureMockMvc
@Import({PostgresTestcontainer.class, TestClock.Config.class, InMemoryFileStore.Config.class})
class McpUndoImportTest {

  static final String IMPORT = "vision-2025";

  @Autowired MockMvc mvc;
  @Autowired JdbcTemplate jdbc;
  @Autowired TestClock clock;
  @Autowired InMemoryFileStore files;
  @Autowired ConfigurableApplicationContext app;
  @LocalServerPort int port;

  Browser anna;
  Browser boris;
  final UUID masha = UUID.randomUUID();
  final List<McpSyncClient> clients = new ArrayList<>();
  EventStream events;

  /** The import's records: the Condition, its two notes and their Documents. */
  String vision;

  List<String> notes;
  List<String> documents;

  @BeforeEach
  void annaWithMasha() throws Exception {
    FreshInstallation.reset(jdbc);
    files.reset();
    clock.setToday(LocalDate.of(2026, 12, 20));
    anna = SyncRequests.bootstrapAnna(mvc);
    boris = SyncRequests.loginBoris(mvc, jdbc);
    SyncRequests.pushApplied(
        anna, SyncRequests.upsert("child", masha, "{\"name\":\"Маша\",\"color\":\"teal\"}"));
  }

  @AfterEach
  void close() {
    clients.forEach(McpSyncClient::closeGracefully);
    if (events != null) {
      events.close();
    }
  }

  @Test
  void theImportsLogRowCountsItsDocuments() throws Exception {
    imported(claude(anna));

    anna.get("/api/assistants/actions")
        .andExpect(
            jsonPath("$.actions[*].summary")
                .value(contains("Импорт: 1 наблюдение, 2 заметки, 2 документа")));
  }

  @Test
  void undoDeletesTheImportsRecordsAndFilesAndIsOneLogRow() throws Exception {
    McpSyncClient claude = claude(anna);
    imported(claude);
    long before = SyncRequests.version(SyncRequests.pull(boris, 0));
    clock.set(clock.instant().plus(Duration.ofMinutes(1)));

    String undone = call(claude, "undo_import", arguments("importId", IMPORT));

    assertThat(JsonPath.<Integer>read(undone, "$.deleted")).isEqualTo(5);
    assertThat(JsonPath.<List<Object>>read(undone, "$.kept")).isEmpty();
    String history = call(claude, "get_medical_history", arguments("person", masha.toString()));
    assertThat(JsonPath.<List<Object>>read(history, "$.conditions")).isEmpty();
    String listed = call(claude, "list_documents", arguments("person", masha.toString()));
    assertThat(JsonPath.<List<Object>>read(listed, "$.documents")).isEmpty();
    assertThat(files.keys()).isEmpty();
    assertThat(SyncRequests.change(boris, before, "illness", UUID.fromString(vision)))
        .containsEntry("deleted", true);
    assertThat(SyncRequests.change(boris, before, "document", UUID.fromString(documents.get(0))))
        .containsEntry("deleted", true);
    anna.get("/api/assistants/actions")
        .andExpect(
            jsonPath("$.actions[*].summary")
                .value(
                    contains(
                        "Отмена импорта: удалено 5, оставлено 0",
                        "Импорт: 1 наблюдение, 2 заметки, 2 документа")));
  }

  @Test
  void anotherDeviceGetsChangedAfterTheUndo() throws Exception {
    McpSyncClient claude = claude(anna);
    imported(claude);
    HttpDevice borisPhone = new HttpDevice().at(app);
    borisPhone.send("GET", "/api/auth/session", null);
    borisPhone.send(
        "POST", "/api/auth/login", "{\"email\":\"boris@example.com\",\"password\":\"boris-pass\"}");
    events = EventStream.open(borisPhone, "/api/sync/events");
    events.nextChanged();

    call(claude, "undo_import", arguments("importId", IMPORT));

    long latest = SyncRequests.version(SyncRequests.pull(boris, 0).andExpect(status().isOk()));
    assertThat(events.nextChanged()).isEqualTo("{\"version\":%d}".formatted(latest));
  }

  @Test
  void aRecordChangedSinceIsKeptAndNamedWithWhatHoldsIt() throws Exception {
    McpSyncClient claude = claude(anna);
    imported(claude);
    SyncRequests.pushApplied(
        anna,
        SyncRequests.upsert(
            "illness_event", UUID.fromString(notes.get(0)), "{\"title\":\"Окулист: -0,5!\"}"));
    clock.set(clock.instant().plus(Duration.ofMinutes(1)));

    String undone = call(claude, "undo_import", arguments("importId", IMPORT));

    assertThat(JsonPath.<Integer>read(undone, "$.deleted")).isEqualTo(2);
    assertThat(JsonPath.<List<String>>read(undone, "$.kept[*].id"))
        .containsExactlyInAnyOrder(notes.get(0), documents.get(0), vision);
    assertThat(
            JsonPath.<List<String>>read(
                undone, "$.kept[?(@.id=='%s')].reason".formatted(notes.get(0))))
        .containsExactly("changed");
    assertThat(JsonPath.<List<String>>read(undone, "$.kept[?(@.id=='%s')].kind".formatted(vision)))
        .containsExactly("condition");
    String history = call(claude, "get_medical_history", arguments("person", masha.toString()));
    assertThat(JsonPath.<List<String>>read(history, "$.conditions[0].events[*].id"))
        .containsExactly(notes.get(0));
    assertThat(files.keys()).containsExactly("documents/" + documents.get(0));
    anna.get("/api/assistants/actions")
        .andExpect(
            jsonPath("$.actions[0].summary").value("Отмена импорта: удалено 2, оставлено 3"));
  }

  @Test
  void anIllnessOrConditionHoldingRecordsFromOutsideTheImportIsKept() throws Exception {
    McpSyncClient claude = claude(anna);
    imported(claude);
    UUID annasNote = UUID.randomUUID();
    SyncRequests.pushApplied(
        anna,
        SyncRequests.upsert(
            "illness_event",
            annasNote,
            "{\"illnessId\":\"%s\",\"kind\":\"NOTE\",\"date\":\"2026-12-19\",\"title\":\"Очки\"}"
                .formatted(vision)));

    String undone = call(claude, "undo_import", arguments("importId", IMPORT));

    assertThat(JsonPath.<Integer>read(undone, "$.deleted")).isEqualTo(4);
    assertThat(JsonPath.<List<String>>read(undone, "$.kept[*].id")).containsExactly(vision);
    String history = call(claude, "get_medical_history", arguments("person", masha.toString()));
    assertThat(JsonPath.<List<String>>read(history, "$.conditions[0].events[*].id"))
        .containsExactly(annasNote.toString());
  }

  @Test
  void anImportCanBeUndoneForSevenDays() throws Exception {
    McpSyncClient claude = claude(anna);
    imported(claude);

    clock.set(clock.instant().plus(Duration.ofDays(7)));
    String undone = call(claude, "undo_import", arguments("importId", IMPORT));

    assertThat(JsonPath.<Integer>read(undone, "$.deleted")).isEqualTo(5);
  }

  @Test
  void afterSevenDaysAnImportIsExpiredAndStays() throws Exception {
    McpSyncClient claude = claude(anna);
    imported(claude);

    clock.set(clock.instant().plus(Duration.ofDays(7)).plusSeconds(1));
    String expired = error(claude, "undo_import", arguments("importId", IMPORT));

    assertThat(JsonPath.<String>read(expired, "$.code")).isEqualTo("medical.import_expired");
    assertThat(JsonPath.<String>read(expired, "$.message")).contains("7 дней");
    String history = call(claude, "get_medical_history", arguments("person", masha.toString()));
    assertThat(JsonPath.<List<Object>>read(history, "$.conditions[0].events")).hasSize(2);
  }

  @Test
  void anotherMembersOrAssistantsImportIdIsNotFound() throws Exception {
    McpSyncClient annasClaude = claude(anna);
    imported(annasClaude);

    String byBoris = error(claude(boris), "undo_import", arguments("importId", IMPORT));
    String byChatGpt = error(chatGpt(anna), "undo_import", arguments("importId", IMPORT));
    String unknown = error(annasClaude, "undo_import", arguments("importId", "other"));

    for (String refused : List.of(byBoris, byChatGpt, unknown)) {
      assertThat(JsonPath.<String>read(refused, "$.code")).isEqualTo("medical.not_found");
    }
    String history =
        call(annasClaude, "get_medical_history", arguments("person", masha.toString()));
    assertThat(JsonPath.<List<Object>>read(history, "$.conditions[0].events")).hasSize(2);
  }

  /** Imports a Condition with two notes, each with an uploaded Document, as {@link #IMPORT}. */
  void imported(McpSyncClient claude) throws Exception {
    vision =
        JsonPath.read(
            call(
                claude,
                "create_condition",
                arguments("person", masha.toString(), "name", "Зрение", "importId", IMPORT)),
            "$.illness.id");
    notes = new ArrayList<>();
    documents = new ArrayList<>();
    for (String text : List.of("Окулист: -0,5", "Окулист: -0,75")) {
      String documentId = uploaded(claude, text + ".pdf");
      documents.add(documentId);
      notes.add(
          JsonPath.read(
              call(
                  claude,
                  "add_note",
                  arguments(
                      "illnessOrConditionId",
                      vision,
                      "date",
                      "2025-05-01",
                      "text",
                      text,
                      "documentId",
                      documentId,
                      "importId",
                      IMPORT)),
              "$.event.id"));
    }
  }

  String uploaded(McpSyncClient claude, String fileName) throws Exception {
    String url =
        JsonPath.read(
            call(
                claude,
                "start_upload",
                arguments(
                    "person",
                    masha.toString(),
                    "fileName",
                    fileName,
                    "mimeType",
                    "application/pdf",
                    "size",
                    McpUploadTest.PDF.length,
                    "importId",
                    IMPORT)),
            "$.uploadUrl");
    HttpResponse<String> put =
        HttpClient.newHttpClient()
            .send(
                HttpRequest.newBuilder(
                        URI.create("http://localhost:" + port + URI.create(url).getRawPath()))
                    .PUT(HttpRequest.BodyPublishers.ofByteArray(McpUploadTest.PDF))
                    .build(),
                HttpResponse.BodyHandlers.ofString());
    assertThat(put.statusCode()).as(put.body()).isEqualTo(201);
    return JsonPath.read(put.body(), "$.documentId");
  }

  McpSyncClient claude(Browser member) throws Exception {
    McpSyncClient client = McpClients.claudeWritingMedicalOf(mvc, member, port);
    clients.add(client);
    return client;
  }

  /** ChatGPT connected by the Member with «Чтение» and «Запись» on. */
  McpSyncClient chatGpt(Browser member) throws Exception {
    String redirect = "https://chatgpt.com/connector_platform_oauth_redirect";
    String clientId = Assistants.register(mvc, "ChatGPT", redirect);
    Assistants.Tokens tokens =
        Assistants.connect(
            mvc,
            member,
            Attempt.of(clientId, redirect).asking("family medical medical_write offline_access"),
            "family",
            "medical",
            "medical_write",
            "offline_access");
    McpSyncClient client = McpClients.client(port, tokens.accessToken());
    client.initialize();
    clients.add(client);
    return client;
  }
}
