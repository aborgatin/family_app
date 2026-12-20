package io.github.aborgatin.familyapp.mcp;

import static io.github.aborgatin.familyapp.mcp.McpClients.call;
import static io.github.aborgatin.familyapp.mcp.McpClients.error;
import static io.github.aborgatin.familyapp.mcp.McpMedicalWriteToolsTest.arguments;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;

import com.jayway.jsonpath.JsonPath;
import io.github.aborgatin.familyapp.Browser;
import io.github.aborgatin.familyapp.FreshInstallation;
import io.github.aborgatin.familyapp.PostgresTestcontainer;
import io.github.aborgatin.familyapp.SyncRequests;
import io.github.aborgatin.familyapp.TestClock;
import io.github.aborgatin.familyapp.medical.InMemoryFileStore;
import io.modelcontextprotocol.client.McpSyncClient;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

/**
 * Uploading a Document in two steps (spec #167 "Upload in two steps"; ticket #180): {@code
 * start_upload} through the MCP client, then an HTTP PUT of the file to its one-time URL on the
 * test's real port, as {@code curl -T} sends it.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureMockMvc
@Import({PostgresTestcontainer.class, TestClock.Config.class, InMemoryFileStore.Config.class})
@ExtendWith(OutputCaptureExtension.class)
class McpUploadTest {

  static final byte[] PDF =
      "%PDF-1.7\n1 0 obj << /Type /Catalog >> endobj\nАнализ крови\n%%EOF"
          .getBytes(StandardCharsets.UTF_8);
  static final byte[] PNG = {
    (byte) 0x89, 'P', 'N', 'G', '\r', '\n', 0x1a, '\n', 0, 0, 0, 13, 'I', 'H', 'D', 'R'
  };

  @Autowired MockMvc mvc;
  @Autowired JdbcTemplate jdbc;
  @Autowired TestClock clock;
  @Autowired InMemoryFileStore files;
  @LocalServerPort int port;

  Browser anna;
  final UUID masha = UUID.randomUUID();
  final List<McpSyncClient> clients = new ArrayList<>();

  @BeforeEach
  void annaWithMasha() throws Exception {
    FreshInstallation.reset(jdbc);
    files.reset();
    clock.setToday(LocalDate.of(2026, 12, 20));
    anna = SyncRequests.bootstrapAnna(mvc);
    SyncRequests.pushApplied(
        anna, SyncRequests.upsert("child", masha, "{\"name\":\"Маша\",\"color\":\"teal\"}"));
  }

  @AfterEach
  void closeClients() {
    clients.forEach(McpSyncClient::closeGracefully);
  }

  @Test
  void anUploadedFileBecomesADocumentOnTheCard() throws Exception {
    McpSyncClient claude = claude();

    String started =
        call(
            claude,
            "start_upload",
            arguments(
                "person",
                masha.toString(),
                "fileName",
                "Анализ крови.pdf",
                "mimeType",
                "application/pdf",
                "size",
                PDF.length));
    HttpResponse<String> put = put(JsonPath.read(started, "$.uploadUrl"), PDF);

    assertThat(put.statusCode()).as(put.body()).isEqualTo(201);
    String documentId = JsonPath.read(put.body(), "$.documentId");
    String listed = call(claude, "list_documents", arguments("person", masha.toString()));
    assertThat(JsonPath.<List<String>>read(listed, "$.documents[*].id"))
        .containsExactly(documentId);
    assertThat(JsonPath.<List<String>>read(listed, "$.documents[*].title"))
        .containsExactly("Анализ крови");
    assertThat(JsonPath.<List<String>>read(listed, "$.documents[*].date"))
        .containsExactly("2026-12-20");
    assertThat(files.get("documents/" + documentId)).isPresent();
    assertThat(Arrays.equals(files.get("documents/" + documentId).get(), PDF))
        .as("stored encrypted")
        .isFalse();
  }

  @Test
  void anUploadUrlTakesOneUpload() throws Exception {
    String url = uploadUrl(claude(), "Анализ.pdf", "application/pdf", PDF.length);

    assertThat(put(url, PDF).statusCode()).isEqualTo(201);
    HttpResponse<String> again = put(url, PDF);

    assertThat(again.statusCode()).isEqualTo(410);
    assertThat(JsonPath.<String>read(again.body(), "$.code")).isEqualTo("assistant_upload.gone");
    assertThat(files.keys()).hasSize(1);
  }

  @Test
  void anUploadUrlExpiresAfterTenMinutes() throws Exception {
    McpSyncClient claude = claude();
    String late = uploadUrl(claude, "Анализ.pdf", "application/pdf", PDF.length);
    String inTime = uploadUrl(claude, "Анализ.pdf", "application/pdf", PDF.length);

    clock.set(clock.instant().plus(Duration.ofMinutes(10)).minusSeconds(1));
    assertThat(put(inTime, PDF).statusCode()).isEqualTo(201);
    clock.set(clock.instant().plusSeconds(1));
    HttpResponse<String> expired = put(late, PDF);

    assertThat(expired.statusCode()).isEqualTo(410);
    assertThat(JsonPath.<String>read(expired.body(), "$.code")).isEqualTo("assistant_upload.gone");
    assertThat(files.keys()).hasSize(1);
  }

  @Test
  void anUploadUrlTakesOnlyPut() throws Exception {
    String url = uploadUrl(claude(), "Анализ.pdf", "application/pdf", PDF.length);

    for (String method : List.of("POST", "PATCH", "DELETE")) {
      assertThat(send(url, method, PDF).statusCode()).as(method).isEqualTo(405);
    }
    assertThat(send(url, "GET", new byte[0]).statusCode()).isEqualTo(405);

    assertThat(files.keys()).isEmpty();
    assertThat(put(url, PDF).statusCode()).as("still unused").isEqualTo(201);
  }

  @Test
  void theTypeIsToldByTheFilesSignatureNotByTheDeclaredOne() throws Exception {
    McpSyncClient claude = claude();
    String png = uploadUrl(claude, "Рентген.pdf", "application/pdf", PNG.length);
    String text = uploadUrl(claude, "Анализ.pdf", "application/pdf", 100);
    byte[] heic = {0, 0, 0, 24, 'f', 't', 'y', 'p', 'h', 'e', 'i', 'c', 0, 0, 0, 0};
    String photo = uploadUrl(claude, "Фото.jpg", "image/jpeg", heic.length);

    assertThat(put(png, PNG).statusCode()).isEqualTo(201);
    HttpResponse<String> notAFile = put(text, "просто текст".getBytes(StandardCharsets.UTF_8));
    HttpResponse<String> notAccepted = put(photo, heic);

    assertThat(notAFile.statusCode()).isEqualTo(415);
    assertThat(JsonPath.<String>read(notAFile.body(), "$.code"))
        .isEqualTo("document.unsupported_type");
    assertThat(notAccepted.statusCode()).isEqualTo(415);
    String listed = call(claude, "list_documents", arguments("person", masha.toString()));
    assertThat(JsonPath.<List<String>>read(listed, "$.documents[*].type")).containsExactly("png");
    assertThat(files.keys()).hasSize(1);
  }

  @Test
  void aFileLargerThanDeclaredIsTooLarge() throws Exception {
    String url = uploadUrl(claude(), "Анализ.pdf", "application/pdf", PDF.length - 1);

    HttpResponse<String> put = put(url, PDF);

    assertThat(put.statusCode()).isEqualTo(413);
    assertThat(JsonPath.<String>read(put.body(), "$.code")).isEqualTo("document.too_large");
    assertThat(files.keys()).isEmpty();
  }

  @Test
  void startUploadRefusesOtherTypesAndFilesOverTwentyMegabytes() throws Exception {
    McpSyncClient claude = claude();

    String heic =
        error(
            claude,
            "start_upload",
            arguments(
                "person", "me", "fileName", "IMG.heic", "mimeType", "image/heic", "size", 100));
    String huge =
        error(
            claude,
            "start_upload",
            arguments(
                "person",
                "me",
                "fileName",
                "Скан.pdf",
                "mimeType",
                "application/pdf",
                "size",
                20 * 1024 * 1024 + 1));

    assertThat(JsonPath.<String>read(heic, "$.code")).isEqualTo("document.unsupported_type");
    assertThat(JsonPath.<String>read(huge, "$.code")).isEqualTo("document.too_large");
    assertThat(JsonPath.<String>read(huge, "$.message")).contains("20 МБ");
  }

  @Test
  void startUploadNeedsACardTheMemberSees() throws Exception {
    String boris = SyncRequests.memberId(SyncRequests.loginBoris(mvc, jdbc));

    String refused =
        error(
            claude(),
            "start_upload",
            arguments(
                "person",
                boris,
                "fileName",
                "Анализ.pdf",
                "mimeType",
                "application/pdf",
                "size",
                10));

    assertThat(JsonPath.<String>read(refused, "$.code")).isEqualTo("medical.not_found");
  }

  @Test
  void anUploadOutsideAnImportIsALogRow() throws Exception {
    String url = uploadUrl(claude(), "Анализ крови.pdf", "application/pdf", PDF.length);

    put(url, PDF);

    anna.get("/api/assistants/actions")
        .andExpect(
            jsonPath("$.actions[*].summary")
                .value(contains("Загрузил документ «Анализ крови» — Маша")));
  }

  @Test
  void addNoteAttachesAnUploadedDocumentDatedLikeTheNote() throws Exception {
    McpSyncClient claude = claude();
    String otitis =
        JsonPath.read(
            call(claude, "create_illness", arguments("person", masha.toString(), "name", "Отит")),
            "$.illness.id");
    String documentId =
        JsonPath.read(
            put(uploadUrl(claude, "Анализ крови.pdf", "application/pdf", PDF.length), PDF).body(),
            "$.documentId");

    String noted =
        call(
            claude,
            "add_note",
            arguments(
                "illnessOrConditionId",
                otitis,
                "date",
                "2026-11-02",
                "text",
                "Анализ крови",
                "documentId",
                documentId));

    String eventId = JsonPath.read(noted, "$.event.id");
    assertThat(JsonPath.<String>read(noted, "$.event.documentId")).isEqualTo(documentId);
    String history = call(claude, "get_medical_history", arguments("person", masha.toString()));
    assertThat(JsonPath.<List<String>>read(history, "$.illnesses[0].events[*].documentId"))
        .containsExactly(documentId);
    String listed = call(claude, "list_documents", arguments("person", masha.toString()));
    assertThat(JsonPath.<List<String>>read(listed, "$.documents[*].event.id"))
        .containsExactly(eventId);
    assertThat(JsonPath.<List<String>>read(listed, "$.documents[*].date"))
        .containsExactly("2026-11-02");
  }

  @Test
  void addNoteTakesOnlyADocumentOfTheSameCardOnNoOtherEvent() throws Exception {
    McpSyncClient claude = claude();
    String otitis =
        JsonPath.read(
            call(claude, "create_illness", arguments("person", masha.toString(), "name", "Отит")),
            "$.illness.id");
    String mine =
        JsonPath.read(
            call(claude, "create_illness", arguments("person", "me", "name", "Грипп")),
            "$.illness.id");
    String documentId =
        JsonPath.read(
            put(uploadUrl(claude, "Анализ.pdf", "application/pdf", PDF.length), PDF).body(),
            "$.documentId");
    String unattached =
        JsonPath.read(
            put(uploadUrl(claude, "Скан.pdf", "application/pdf", PDF.length), PDF).body(),
            "$.documentId");
    call(claude, "add_note", note(otitis, documentId));

    String onAnotherEvent = error(claude, "add_note", note(otitis, documentId));
    String onAnotherCard = error(claude, "add_note", note(mine, unattached));

    assertThat(JsonPath.<String>read(onAnotherEvent, "$.code")).isEqualTo("validation.failed");
    assertThat(JsonPath.<String>read(onAnotherCard, "$.code")).isEqualTo("medical.not_found");
    String history = call(claude, "get_medical_history", arguments("person", masha.toString()));
    assertThat(JsonPath.<List<Object>>read(history, "$.illnesses[0].events")).hasSize(1);
  }

  @Test
  void theUploadUrlsTokenIsWrittenToNoLog(CapturedOutput output) throws Exception {
    McpSyncClient claude = claude();
    List<String> urls = new ArrayList<>();
    for (int i = 0; i < 4; i++) {
      urls.add(uploadUrl(claude, "Анализ.pdf", "application/pdf", PDF.length));
    }

    send(urls.get(0), "GET", new byte[0]);
    put(urls.get(0), PDF);
    put(urls.get(0), PDF);
    put(urls.get(1), "текст".getBytes(StandardCharsets.UTF_8));
    put(urls.get(2), new byte[PDF.length + 1]);
    clock.set(clock.instant().plus(Duration.ofHours(1)));
    put(urls.get(3), PDF);

    for (String url : urls) {
      String token = url.substring(url.lastIndexOf('/') + 1);
      assertThat(output.getAll()).doesNotContain(token);
    }
    assertThat(output.getAll()).doesNotContain("/api/assistants/uploads/");
  }

  static Map<String, Object> note(String illnessId, String documentId) {
    return arguments(
        "illnessOrConditionId",
        illnessId,
        "date",
        "2026-12-20",
        "text",
        "Анализ",
        "documentId",
        documentId);
  }

  String uploadUrl(McpSyncClient claude, String fileName, String mimeType, int size) {
    return JsonPath.read(
        call(
            claude,
            "start_upload",
            arguments(
                "person",
                masha.toString(),
                "fileName",
                fileName,
                "mimeType",
                mimeType,
                "size",
                size)),
        "$.uploadUrl");
  }

  McpSyncClient claude() throws Exception {
    McpSyncClient client = McpClients.claudeWritingMedicalOf(mvc, anna, port);
    clients.add(client);
    return client;
  }

  HttpResponse<String> put(String uploadUrl, byte[] body) throws Exception {
    return send(uploadUrl, "PUT", body);
  }

  /** Sends the body to the upload URL, which names the app's issuer: here, the test's port. */
  HttpResponse<String> send(String uploadUrl, String method, byte[] body) throws Exception {
    URI url = URI.create(uploadUrl);
    URI local = URI.create("http://localhost:" + port + url.getRawPath());
    return HttpClient.newHttpClient()
        .send(
            HttpRequest.newBuilder(local)
                .timeout(Duration.ofSeconds(30))
                .method(method, HttpRequest.BodyPublishers.ofByteArray(body))
                .build(),
            HttpResponse.BodyHandlers.ofString());
  }
}
