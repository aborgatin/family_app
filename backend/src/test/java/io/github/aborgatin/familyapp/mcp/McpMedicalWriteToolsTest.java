package io.github.aborgatin.familyapp.mcp;

import static io.github.aborgatin.familyapp.mcp.McpClients.call;
import static io.github.aborgatin.familyapp.mcp.McpClients.error;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;

import com.jayway.jsonpath.JsonPath;
import io.github.aborgatin.familyapp.Browser;
import io.github.aborgatin.familyapp.FreshInstallation;
import io.github.aborgatin.familyapp.MedicalOperations;
import io.github.aborgatin.familyapp.PostgresTestcontainer;
import io.github.aborgatin.familyapp.SyncRequests;
import io.github.aborgatin.familyapp.TestClock;
import io.github.aborgatin.familyapp.mcp.Assistants.Attempt;
import io.github.aborgatin.familyapp.mcp.Assistants.Pkce;
import io.modelcontextprotocol.client.McpSyncClient;
import io.modelcontextprotocol.spec.McpSchema;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

/**
 * The Medical write tools (spec #167 "Tools" Medical write; ticket #179) through the MCP Java SDK's
 * client: shown and run only with the {@code medical_write} scope (granted only with {@code
 * medical}), writing through the sync push on the Member's own card and the Children's, never the
 * other Member's. Notifications of these writes are in {@code McpNotificationsTest}.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureMockMvc
@Import({PostgresTestcontainer.class, TestClock.Config.class})
class McpMedicalWriteToolsTest {

  static final List<String> WRITE_TOOLS =
      List.of(
          "create_illness",
          "create_condition",
          "log_dose",
          "log_temperature",
          "add_note",
          "start_upload",
          "undo_import");

  @Autowired MockMvc mvc;
  @Autowired JdbcTemplate jdbc;
  @Autowired TestClock clock;
  @LocalServerPort int port;

  Browser anna;
  Browser boris;
  final UUID masha = UUID.randomUUID();
  final UUID nurofen = UUID.randomUUID();
  final UUID nurofenForte = UUID.randomUUID();
  final UUID paracetamol = UUID.randomUUID();
  final List<McpSyncClient> clients = new ArrayList<>();

  @BeforeEach
  void annaAndBorisWithMasha() throws Exception {
    FreshInstallation.reset(jdbc);
    clock.setToday(LocalDate.of(2026, 12, 20));
    anna = SyncRequests.bootstrapAnna(mvc);
    boris = SyncRequests.loginBoris(mvc, jdbc);
    SyncRequests.pushApplied(
        anna,
        SyncRequests.upsert("child", masha, "{\"name\":\"Маша\",\"color\":\"teal\"}"),
        MedicalOperations.medicine(nurofen, "Нурофен 100 мг/5 мл"),
        MedicalOperations.medicine(nurofenForte, "Нурофен Форте"),
        MedicalOperations.medicine(paracetamol, "Парацетамол 120 мг/5 мл"));
  }

  @AfterEach
  void closeClients() {
    clients.forEach(McpSyncClient::closeGracefully);
  }

  @Test
  void theWriteToolsAreListedOnlyWithMedicalWrite() throws Exception {
    assertThat(names(withWrite(anna).listTools().tools())).containsAll(WRITE_TOOLS);
    assertThat(names(readOnly(anna).listTools().tools()))
        .contains("get_medical_history")
        .doesNotContainAnyElementsOf(WRITE_TOOLS);
  }

  @Test
  void undoImportIsTheOnlyDestructiveTool() throws Exception {
    assertThat(withWrite(anna).listTools().tools())
        .filteredOn(tool -> !Boolean.FALSE.equals(tool.annotations().destructiveHint()))
        .extracting(McpSchema.Tool::name)
        .containsExactly("undo_import");
  }

  @Test
  void withoutMedicalWriteEachWriteToolIsScopeRequired() throws Exception {
    McpSyncClient client = readOnly(anna);

    for (String tool : WRITE_TOOLS) {
      String answer = error(client, tool, Map.of("person", "me", "name", "Отит"));
      assertThat(JsonPath.<String>read(answer, "$.code")).isEqualTo("medical.scope_required");
      assertThat(JsonPath.<String>read(answer, "$.params.scope")).isEqualTo("medical_write");
    }
  }

  @Test
  void writeIsGrantedOnlyWithRead() throws Exception {
    McpSyncClient writeAlone = connected(anna, "family", "medical_write", "offline_access");

    assertThat(
            JsonPath.<List<String>>read(
                call(writeAlone, "whoami", Map.of()), "$.medicalPermissions"))
        .isEmpty();
    assertThat(names(writeAlone.listTools().tools())).doesNotContainAnyElementsOf(WRITE_TOOLS);
    String refused = error(writeAlone, "create_illness", arguments("person", "me", "name", "Отит"));
    assertThat(JsonPath.<String>read(refused, "$.code")).isEqualTo("medical.scope_required");
    assertThat(
            JsonPath.<List<Object>>read(
                call(withWrite(anna), "get_medical_history", arguments("person", "me")),
                "$.illnesses"))
        .isEmpty();
    assertThat(
            JsonPath.<List<String>>read(
                call(withWrite(boris), "whoami", Map.of()), "$.medicalPermissions"))
        .containsExactly("read", "write");
  }

  @Test
  void createIllnessAndCreateConditionAddThemToTheCard() throws Exception {
    McpSyncClient claude = withWrite(anna);

    String otitis =
        call(claude, "create_illness", arguments("person", masha.toString(), "name", " Отит "));
    String old =
        call(
            claude,
            "create_illness",
            arguments("person", masha.toString(), "name", "Ветрянка", "ended", true));
    String vision =
        call(
            claude,
            "create_condition",
            arguments("person", "me", "name", "Зрение", "description", "-0,5"));

    String otitisId = JsonPath.read(otitis, "$.illness.id");
    assertThat(JsonPath.<String>read(otitis, "$.illness.name")).isEqualTo("Отит");
    assertThat(JsonPath.<String>read(otitis, "$.url"))
        .isEqualTo("https://localhost/children/" + masha + "/medical/illnesses/" + otitisId);
    assertThat(JsonPath.<Boolean>read(old, "$.illness.ended")).isTrue();
    String mashas = call(claude, "get_medical_history", arguments("person", masha.toString()));
    assertThat(JsonPath.<List<String>>read(mashas, "$.illnesses[*].name"))
        .containsExactlyInAnyOrder("Отит", "Ветрянка");
    assertThat(JsonPath.<List<Boolean>>read(mashas, "$.illnesses[?(@.name=='Ветрянка')].ended"))
        .containsExactly(true);
    String annas = call(claude, "get_medical_history", arguments("person", "me"));
    assertThat(JsonPath.<Map<String, Object>>read(annas, "$.conditions[0]"))
        .containsEntry("id", JsonPath.read(vision, "$.illness.id"))
        .containsEntry("name", "Зрение")
        .containsEntry("description", "-0,5");
  }

  @Test
  void logDoseByAMedicinesNameJoinsTheIllnessWithAnEventInTheLast48Hours() throws Exception {
    UUID cold = UUID.randomUUID();
    SyncRequests.pushApplied(
        anna,
        MedicalOperations.illnessOf("childId", masha, cold, "Простуда"),
        MedicalOperations.temperature(UUID.randomUUID(), cold, "2026-12-18", "13:00", 37.9));
    McpSyncClient claude = withWrite(boris);

    String logged =
        call(
            claude,
            "log_dose",
            arguments(
                "person",
                masha.toString(),
                "medicineName",
                "парацетамол",
                "amount",
                "5 мл",
                "at",
                "2026-12-20T11:30",
                "temperature",
                38.4));

    assertThat(JsonPath.<String>read(logged, "$.illness.id")).isEqualTo(cold.toString());
    assertThat(JsonPath.<Boolean>read(logged, "$.illness.new")).isFalse();
    assertThat(JsonPath.<Map<String, Object>>read(logged, "$.event"))
        .containsEntry("kind", "medicine_dose")
        .containsEntry("date", "2026-12-20")
        .containsEntry("time", "11:30")
        .containsEntry(
            "medicine", Map.of("id", paracetamol.toString(), "name", "Парацетамол 120 мг/5 мл"))
        .containsEntry("amount", "5 мл")
        .containsEntry("temperature", 38.4);
    String history = call(claude, "get_medical_history", arguments("person", masha.toString()));
    assertThat(JsonPath.<List<String>>read(history, "$.illnesses[0].events[*].kind"))
        .containsExactly("temperature", "medicine_dose");
  }

  @Test
  void withoutARecentIllnessADoseOrTemperatureStartsANewOneNamedAfterItsDay() throws Exception {
    UUID cold = UUID.randomUUID();
    UUID flu = UUID.randomUUID();
    SyncRequests.pushApplied(
        anna,
        MedicalOperations.illnessOf("childId", masha, cold, "Простуда"),
        MedicalOperations.temperature(UUID.randomUUID(), cold, "2026-12-18", "11:00", 37.9),
        MedicalOperations.illnessOf("childId", masha, flu, "Грипп"),
        MedicalOperations.temperature(UUID.randomUUID(), flu, "2026-12-20", "08:00", 38.0),
        SyncRequests.upsert("illness", flu, "{\"ended\":true}"));
    McpSyncClient claude = withWrite(anna);

    String measured =
        call(
            claude,
            "log_temperature",
            arguments("person", masha.toString(), "value", 38.5, "at", "2026-12-19"));

    assertThat(JsonPath.<Boolean>read(measured, "$.illness.new")).isTrue();
    assertThat(JsonPath.<String>read(measured, "$.illness.name"))
        .isEqualTo("Болезнь 19 декабря 2026");
    assertThat(JsonPath.<Map<String, Object>>read(measured, "$.event"))
        .containsEntry("kind", "temperature")
        .containsEntry("date", "2026-12-19")
        .containsEntry("time", null)
        .containsEntry("temperature", 38.5);
    String history = call(claude, "get_medical_history", arguments("person", masha.toString()));
    assertThat(JsonPath.<List<String>>read(history, "$.illnesses[*].name"))
        .contains("Болезнь 19 декабря 2026");
  }

  @Test
  void aMedicineNameMatchingNoneOrSeveralIsMedicineNotFoundAndCreatesNone() throws Exception {
    McpSyncClient claude = withWrite(anna);

    for (String name : List.of("нурофен", "аспирин")) {
      String answer =
          error(
              claude,
              "log_dose",
              arguments(
                  "person",
                  masha.toString(),
                  "medicineName",
                  name,
                  "amount",
                  "5 мл",
                  "at",
                  "2026-12-20T10:00"));
      assertThat(JsonPath.<String>read(answer, "$.code")).isEqualTo("medical.medicine_not_found");
      assertThat(JsonPath.<List<String>>read(answer, "$.params.medicines[*].name"))
          .containsExactly("Нурофен 100 мг/5 мл", "Нурофен Форте", "Парацетамол 120 мг/5 мл");
      assertThat(JsonPath.<List<String>>read(answer, "$.params.medicines[*].id"))
          .contains(nurofen.toString());
    }
    String exact =
        call(
            claude,
            "log_dose",
            arguments(
                "person",
                masha.toString(),
                "medicineName",
                "нурофен форте",
                "amount",
                "5 мл",
                "at",
                "2026-12-20T10:00"));
    assertThat(JsonPath.<String>read(exact, "$.event.medicine.id"))
        .isEqualTo(nurofenForte.toString());
    String history = call(claude, "get_medical_history", arguments("person", masha.toString()));
    assertThat(JsonPath.<List<String>>read(history, "$.medicines[*].id")).hasSize(3);
  }

  @Test
  void addNoteAddsANoteEventToAnIllnessOrCondition() throws Exception {
    UUID vision = UUID.randomUUID();
    SyncRequests.pushApplied(
        anna,
        SyncRequests.upsert(
            "illness",
            vision,
            "{\"childId\":\"%s\",\"kind\":\"CONDITION\",\"name\":\"Зрение\"}".formatted(masha)));
    McpSyncClient claude = withWrite(anna);

    String noted =
        call(
            claude,
            "add_note",
            arguments(
                "illnessOrConditionId",
                vision.toString(),
                "date",
                "2026-11-20",
                "time",
                "09:15",
                "text",
                "Сходили к окулисту"));

    assertThat(JsonPath.<Map<String, Object>>read(noted, "$.event"))
        .containsEntry("kind", "note")
        .containsEntry("date", "2026-11-20")
        .containsEntry("time", "09:15")
        .containsEntry("title", "Сходили к окулисту");
    assertThat(JsonPath.<String>read(noted, "$.url"))
        .isEqualTo("https://localhost/children/" + masha + "/medical/illnesses/" + vision);
    String history = call(claude, "get_medical_history", arguments("person", masha.toString()));
    assertThat(JsonPath.<List<String>>read(history, "$.conditions[0].events[*].title"))
        .containsExactly("Сходили к окулисту");
  }

  @Test
  void anotherMembersCardIsNotFound() throws Exception {
    String borisId = SyncRequests.memberId(boris);
    UUID borisFlu = UUID.randomUUID();
    SyncRequests.pushApplied(
        boris, MedicalOperations.illnessOf("memberId", borisId, borisFlu, "Грипп"));
    McpSyncClient annas = withWrite(anna);

    for (String tool : List.of("create_illness", "create_condition")) {
      assertThat(
              JsonPath.<String>read(
                  error(annas, tool, arguments("person", borisId, "name", "Отит")), "$.code"))
          .isEqualTo("medical.not_found");
    }
    assertThat(
            JsonPath.<String>read(
                error(
                    annas,
                    "log_temperature",
                    arguments(
                        "person",
                        "me",
                        "value",
                        38.0,
                        "at",
                        "2026-12-20",
                        "illnessId",
                        borisFlu.toString())),
                "$.code"))
        .isEqualTo("medical.not_found");
    assertThat(
            JsonPath.<String>read(
                error(
                    annas,
                    "add_note",
                    arguments(
                        "illnessOrConditionId",
                        borisFlu.toString(),
                        "date",
                        "2026-12-20",
                        "text",
                        "Кашель")),
                "$.code"))
        .isEqualTo("medical.not_found");
    String borisHistory = call(withWrite(boris), "get_medical_history", arguments("person", "me"));
    assertThat(JsonPath.<List<Object>>read(borisHistory, "$.illnesses[0].events")).isEmpty();
  }

  @Test
  void anIllnessOnAnotherCardTheMemberSeesIsNotFoundForThePersonNamed() throws Exception {
    UUID annasFlu = UUID.randomUUID();
    SyncRequests.pushApplied(
        anna,
        MedicalOperations.illnessOf("memberId", SyncRequests.memberId(anna), annasFlu, "Грипп"));
    McpSyncClient annas = withWrite(anna);

    String refused =
        error(
            annas,
            "log_temperature",
            arguments(
                "person",
                masha.toString(),
                "value",
                38.0,
                "at",
                "2026-12-20",
                "illnessId",
                annasFlu.toString()));

    assertThat(JsonPath.<String>read(refused, "$.code")).isEqualTo("medical.not_found");
    String annasHistory = call(annas, "get_medical_history", arguments("person", "me"));
    assertThat(JsonPath.<List<Object>>read(annasHistory, "$.illnesses[0].events")).isEmpty();
  }

  @Test
  void aDryRunAnswersWhatWouldBeCreatedAndWritesAndLogsNothing() throws Exception {
    McpSyncClient claude = withWrite(anna);

    String planned =
        call(
            claude,
            "log_dose",
            arguments(
                "person",
                masha.toString(),
                "medicineId",
                nurofen.toString(),
                "amount",
                "5 мл",
                "at",
                "2026-12-20T10:00",
                "dryRun",
                true));
    call(
        claude,
        "create_condition",
        arguments("person", masha.toString(), "name", "Зрение", "dryRun", true));

    assertThat(JsonPath.<Boolean>read(planned, "$.dryRun")).isTrue();
    assertThat(JsonPath.<Boolean>read(planned, "$.illness.new")).isTrue();
    assertThat(JsonPath.<String>read(planned, "$.illness.name"))
        .isEqualTo("Болезнь 20 декабря 2026");
    String history = call(claude, "get_medical_history", arguments("person", masha.toString()));
    assertThat(JsonPath.<List<Object>>read(history, "$.illnesses")).isEmpty();
    assertThat(JsonPath.<List<Object>>read(history, "$.conditions")).isEmpty();
    anna.get("/api/assistants/actions").andExpect(jsonPath("$.actions").isEmpty());
  }

  @Test
  void aDryRunStillChecksWhatItWouldWrite() throws Exception {
    String answer =
        error(
            withWrite(anna),
            "log_temperature",
            arguments(
                "person", masha.toString(), "value", 45.0, "at", "2026-12-20", "dryRun", true));

    assertThat(JsonPath.<String>read(answer, "$.code")).isEqualTo("validation.failed");
    assertThat(JsonPath.<String>read(answer, "$.params.errors[0].field")).isEqualTo("temperature");
  }

  @Test
  void eachWriteOutsideAnImportIsALogRow() throws Exception {
    McpSyncClient claude = withWrite(anna);

    call(
        claude,
        "log_dose",
        arguments(
            "person",
            masha.toString(),
            "medicineName",
            "Парацетамол",
            "amount",
            "5 мл",
            "at",
            "2026-12-20T10:00"));
    call(claude, "create_condition", arguments("person", "me", "name", "Зрение"));

    anna.get("/api/assistants/actions")
        .andExpect(
            jsonPath("$.actions[*].summary")
                .value(
                    containsInAnyOrder(
                        "Создал наблюдение «Зрение»",
                        "Записал приём «Парацетамол 120 мг/5 мл»: 5 мл — Маша")));
  }

  @Test
  void anImportNeedsItsIllnessAndJoinsItWithoutThe48HourRule() throws Exception {
    UUID chickenpox = UUID.randomUUID();
    SyncRequests.pushApplied(
        anna,
        MedicalOperations.illnessOf("childId", masha, chickenpox, "Ветрянка"),
        SyncRequests.upsert("illness", chickenpox, "{\"ended\":true}"));
    McpSyncClient claude = withWrite(anna);

    String withoutIllness =
        error(
            claude,
            "log_temperature",
            arguments(
                "person",
                masha.toString(),
                "value",
                38.0,
                "at",
                "2024-03-02",
                "importId",
                "chickenpox-2024"));
    String imported =
        call(
            claude,
            "log_temperature",
            arguments(
                "person",
                masha.toString(),
                "value",
                38.0,
                "at",
                "2024-03-02",
                "importId",
                "chickenpox-2024",
                "illnessId",
                chickenpox.toString()));

    assertThat(JsonPath.<String>read(withoutIllness, "$.params.errors[0].field"))
        .isEqualTo("illnessId");
    assertThat(JsonPath.<String>read(imported, "$.illness.id")).isEqualTo(chickenpox.toString());
    assertThat(JsonPath.<String>read(imported, "$.importId")).isEqualTo("chickenpox-2024");
  }

  @Test
  void anImportIsOneLogRowUpdatedAsItsRecordsArriveAndItsRecordsAreKept() throws Exception {
    McpSyncClient claude = withWrite(anna);

    String vision =
        call(
            claude,
            "create_condition",
            arguments("person", masha.toString(), "name", "Зрение", "importId", "vision"));
    String visionId = JsonPath.read(vision, "$.illness.id");
    for (String text : List.of("Окулист: -0,5", "Окулист: -0,75")) {
      call(
          claude,
          "add_note",
          arguments(
              "illnessOrConditionId",
              visionId,
              "date",
              "2025-05-01",
              "text",
              text,
              "importId",
              "vision"));
    }

    anna.get("/api/assistants/actions")
        .andExpect(
            jsonPath("$.actions[*].summary").value(contains("Импорт: 1 наблюдение, 2 заметки")));
    assertThat(
            jdbc.queryForList(
                "SELECT kind FROM assistant_import_record"
                    + " WHERE import_id = 'vision' AND assistant = 'CLAUDE' AND member_id = ?",
                String.class,
                UUID.fromString(SyncRequests.memberId(anna))))
        .containsExactlyInAnyOrder("condition", "note", "note");
  }

  /** claude.ai connected by the Member with «Чтение» and «Запись» on. */
  McpSyncClient withWrite(Browser member) throws Exception {
    return connected(member, "family", "medical", "medical_write", "offline_access");
  }

  /** claude.ai asking for every scope, connected by the Member with only «Чтение» on. */
  McpSyncClient readOnly(Browser member) throws Exception {
    return connected(member, "family", "medical", "offline_access");
  }

  private McpSyncClient connected(Browser member, String... granted) throws Exception {
    String clientId = Assistants.register(mvc, "claudeai", Assistants.CLAUDE_AI);
    Attempt attempt =
        new Attempt(
            clientId,
            Assistants.CLAUDE_AI,
            Pkce.create(),
            "family medical medical_write offline_access",
            Assistants.RESOURCE);
    String consentUrl = Assistants.redirect(member.get(attempt.authorizeUrl("s")));
    String code =
        Assistants.query(Assistants.redirect(Assistants.consent(member, consentUrl, granted)))
            .get("code")
            .get(0);
    McpSyncClient client =
        McpClients.client(port, Assistants.exchange(mvc, attempt, code).accessToken());
    client.initialize();
    clients.add(client);
    return client;
  }

  static Map<String, Object> arguments(Object... pairs) {
    Map<String, Object> map = new HashMap<>();
    for (int i = 0; i < pairs.length; i += 2) {
      map.put((String) pairs[i], pairs[i + 1]);
    }
    return map;
  }

  private static List<String> names(List<McpSchema.Tool> tools) {
    return tools.stream().map(McpSchema.Tool::name).toList();
  }
}
