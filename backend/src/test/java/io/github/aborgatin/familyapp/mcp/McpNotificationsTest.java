package io.github.aborgatin.familyapp.mcp;

import static io.github.aborgatin.familyapp.LinkOperations.folder;
import static io.github.aborgatin.familyapp.LinkOperations.linksShown;
import static io.github.aborgatin.familyapp.ListOperations.list;
import static io.github.aborgatin.familyapp.mcp.McpClients.call;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import io.github.aborgatin.familyapp.Browser;
import io.github.aborgatin.familyapp.EventStream;
import io.github.aborgatin.familyapp.FakePushGateway;
import io.github.aborgatin.familyapp.FreshInstallation;
import io.github.aborgatin.familyapp.HttpDevice;
import io.github.aborgatin.familyapp.MedicalOperations;
import io.github.aborgatin.familyapp.PostgresTestcontainer;
import io.github.aborgatin.familyapp.PushDevices;
import io.github.aborgatin.familyapp.SyncRequests;
import io.github.aborgatin.familyapp.TestClock;
import io.github.aborgatin.familyapp.notifications.SchedulerStep;
import io.github.aborgatin.familyapp.notifications.push.PushPayloads;
import io.modelcontextprotocol.client.McpSyncClient;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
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
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

/**
 * Notifications through an Assistant (spec #167; ticket #175), end to end: Items and Links (spec
 * #235, ticket #264) an Assistant adds over {@code /mcp} reach the other Member as a Notification
 * that names the Assistant. The Batch rules for {@code via} (mixed origins, two Assistants) are in
 * {@code notifications.BatchesTest}.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureMockMvc
@Import({PostgresTestcontainer.class, TestClock.Config.class, FakePushGateway.Config.class})
class McpNotificationsTest {

  static final String ANNA_PHONE = "https://web.push.apple.com/anna-phone";

  @Autowired MockMvc mvc;
  @Autowired JdbcTemplate jdbc;
  @Autowired TestClock clock;
  @Autowired FakePushGateway gateway;
  @Autowired SchedulerStep step;
  @Autowired ConfigurableApplicationContext app;
  @LocalServerPort int port;

  Browser anna;
  Browser boris;
  McpClients clients;
  McpSyncClient claude;
  EventStream events;

  @BeforeEach
  void annaAndBoris() throws Exception {
    clients = new McpClients(mvc, port);
    FreshInstallation.reset(jdbc);
    gateway.reset();
    // Half an hour after the marker dose of sentBefore (2 December 2026, 22:00).
    clock.set(LocalDateTime.parse("2026-12-02T22:30").atZone(ZoneId.systemDefault()).toInstant());
    anna = SyncRequests.bootstrapAnna(mvc);
    boris = SyncRequests.loginBoris(mvc, jdbc);
    PushDevices.switchNotifications(anna, true);
    PushDevices.subscribe(anna, ANNA_PHONE).andExpect(status().isNoContent());
  }

  @AfterEach
  void closeClient() {
    clients.close();
    if (events != null) {
      events.close();
    }
  }

  @Test
  void itemsAnAssistantAddsAreANotificationThroughIt() throws Exception {
    UUID shop = UUID.randomUUID();
    SyncRequests.pushApplied(anna, list(shop, "Супермаркет", "SHOPPING", "SHARED"));
    step.run(); // nothing is pending yet
    claude = clients.assistantOf(boris);

    call(
        claude,
        "add_items",
        Map.of(
            "listId",
            shop.toString(),
            "items",
            List.of(Map.of("name", "Молоко"), Map.of("name", "Хлеб"))));
    clock.set(clock.instant().plus(Duration.ofMinutes(2)));
    step.run();

    assertThat(gateway.endpoints()).containsExactly(ANNA_PHONE);
    assertThat(gateway.pushes().get(0).payloadJson().get("via").asText()).isEqualTo("Claude");
    assertThat(gateway.pushes().get(0).payloadJson().get("addedCount").asInt()).isEqualTo(2);
  }

  @Test
  void linksAnAssistantAddsAreOneNotificationThroughIt() throws Exception {
    UUID cinema = UUID.randomUUID();
    SyncRequests.pushApplied(anna, linksShown(true), folder(cinema, "Кино", "SHARED"));
    step.run(); // nothing is pending yet
    claude = clients.assistantOf(boris);

    call(
        claude,
        "add_links",
        Map.of(
            "folderId",
            cinema.toString(),
            "links",
            List.of(
                Map.of("address", "https://example.com/dune", "title", "Дюна"),
                Map.of("address", "https://example.com/desert", "note", "Про пустыню"))));
    clock.set(clock.instant().plus(Duration.ofMinutes(2)));
    step.run();

    assertThat(gateway.endpoints()).containsExactly(ANNA_PHONE);
    assertThat(gateway.pushes().get(0).payloadJson())
        .isEqualTo(
            FakePushGateway.json(
                """
                {"type":"links","actorName":"Борис","actorGrammaticalGender":"MASCULINE",\
                "folderName":"Кино","linkNames":["Дюна","Про пустыню"],"addedCount":2,\
                "via":"Claude","url":"/links/folders/%s"}"""
                    .formatted(cinema)));
  }

  @Test
  void aRecipesIngredientsAnAssistantAddsAreANotificationThroughIt() throws Exception {
    UUID shop = UUID.randomUUID();
    UUID borsch = UUID.randomUUID();
    SyncRequests.pushApplied(
        anna,
        list(shop, "Супермаркет", "SHOPPING", "SHARED"),
        SyncRequests.upsert(
            "recipe",
            borsch,
            "{\"name\":\"Борщ\",\"ingredients\":[{\"id\":\"%s\",\"name\":\"Лук\"},{\"id\":\"%s\",\"name\":\"Говядина\"}]}"
                .formatted(UUID.randomUUID(), UUID.randomUUID())));
    step.run(); // nothing is pending yet
    claude = clients.assistantOf(boris);

    call(
        claude,
        "add_recipe_to_shopping",
        Map.of("recipeId", borsch.toString(), "listId", shop.toString()));
    clock.set(clock.instant().plus(Duration.ofMinutes(2)));
    step.run();

    assertThat(gateway.endpoints()).containsExactly(ANNA_PHONE);
    assertThat(gateway.pushes().get(0).payloadJson().get("via").asText()).isEqualTo("Claude");
    assertThat(gateway.pushes().get(0).payloadJson().get("addedCount").asInt()).isEqualTo(2);
  }

  @Test
  void aDoseAnAssistantLogsNowOnAChildsCardIsPushedThroughIt() throws Exception {
    UUID cold = mashaWithAColdAndIbuprofen();
    claude = clients.writingMedicalOf(boris);

    call(claude, "log_dose", dose(Map.of("illnessId", cold.toString())));

    List<FakePushGateway.Push> sent = sentBefore();
    assertThat(sent).extracting(FakePushGateway.Push::endpoint).containsExactly(ANNA_PHONE);
    assertThat(sent.get(0).payloadJson().get("type").asText()).isEqualTo("dose");
    assertThat(sent.get(0).payloadJson().get("via").asText()).isEqualTo("Claude");
    assertThat(sent.get(0).payloadJson().get("actorName").asText()).isEqualTo("Борис");
  }

  @Test
  void anAssistantImportSendsNoNotification() throws Exception {
    UUID cold = mashaWithAColdAndIbuprofen();
    claude = clients.writingMedicalOf(boris);

    call(claude, "log_dose", dose(Map.of("illnessId", cold.toString(), "importId", "otitis-2025")));

    assertThat(sentBefore()).isEmpty();
  }

  @Test
  void anAssistantsDoseDatedMoreThanADayBackSendsNoNotification() throws Exception {
    UUID cold = mashaWithAColdAndIbuprofen();
    claude = clients.writingMedicalOf(boris);
    String aDayAndAnHourAgo =
        LocalDateTime.ofInstant(clock.instant().minus(Duration.ofHours(25)), ZoneId.systemDefault())
            .truncatedTo(ChronoUnit.MINUTES)
            .toString();

    call(claude, "log_dose", dose(Map.of("illnessId", cold.toString(), "at", aDayAndAnHourAgo)));

    assertThat(sentBefore()).isEmpty();
  }

  @Test
  void aDryRunFiresNoLiveUpdateAndRecordsNoBatchNotificationOrLogRow() throws Exception {
    UUID cold = mashaWithAColdAndIbuprofen();
    HttpDevice annasPhone = new HttpDevice().at(app);
    annasPhone.send("GET", "/api/auth/session", null);
    annasPhone.send(
        "POST", "/api/auth/login", "{\"email\":\"anna@example.com\",\"password\":\"secret123\"}");
    events = EventStream.open(annasPhone, "/api/sync/events");
    events.nextChanged();
    claude = clients.writingMedicalOf(boris);

    call(claude, "log_dose", dose(Map.of("illnessId", cold.toString(), "dryRun", true)));
    call(claude, "log_dose", dose(Map.of("dryRun", true)));
    call(
        claude,
        "log_dose",
        dose(Map.of("illnessId", cold.toString(), "importId", "otitis-2025", "dryRun", true)));
    call(
        claude,
        "create_condition",
        Map.of("person", masha.toString(), "name", "Зрение", "dryRun", true));

    for (String table :
        List.of(
            "pending_batch", "pending_batch_item", "assistant_action", "assistant_import_record")) {
      assertThat(jdbc.queryForObject("SELECT count(*) FROM " + table, Integer.class))
          .as(table)
          .isZero();
    }
    assertThat(sentBefore()).isEmpty();
    long markerDose = SyncRequests.version(SyncRequests.pull(anna, 0).andExpect(status().isOk()));
    assertThat(events.nextChanged()).isEqualTo("{\"version\":%d}".formatted(markerDose));
  }

  private final UUID masha = UUID.randomUUID();
  private final UUID marker = UUID.randomUUID();
  private final UUID ibuprofen = UUID.randomUUID();

  /** Маша with an Illness «ОРВИ» and a marker Illness, and the Medicine Ибупрофен; its id. */
  private UUID mashaWithAColdAndIbuprofen() throws Exception {
    UUID cold = UUID.randomUUID();
    SyncRequests.pushApplied(
        anna,
        SyncRequests.upsert("child", masha, "{\"name\":\"Маша\",\"color\":\"coral\"}"),
        MedicalOperations.illnessOf("childId", masha, cold, "ОРВИ"),
        MedicalOperations.illnessOf("childId", masha, marker, "Отит"),
        MedicalOperations.medicine(ibuprofen, "Ибупрофен 20 мг/мл"));
    return cold;
  }

  /** {@code log_dose} of Ибупрофен for Маша now, with these arguments too. */
  private Map<String, Object> dose(Map<String, Object> more) {
    Map<String, Object> arguments = new HashMap<>();
    arguments.put("person", masha.toString());
    arguments.put("medicineName", "ибупрофен");
    arguments.put("amount", "5 мл");
    arguments.put(
        "at",
        LocalDateTime.ofInstant(clock.instant(), ZoneId.systemDefault())
            .truncatedTo(ChronoUnit.MINUTES)
            .toString());
    arguments.putAll(more);
    return arguments;
  }

  /**
   * The pushes sent for what the test did, once they all have been: Boris logs a dose on the marker
   * Illness from his phone, and its push to Anna, sent after every earlier dose push, is waited for
   * and left out.
   */
  private List<FakePushGateway.Push> sentBefore() throws Exception {
    SyncRequests.pushApplied(
        boris, MedicalOperations.dose(UUID.randomUUID(), marker, ibuprofen, "5 мл", null));
    String markerUrl = PushPayloads.childIllnessUrl(masha, marker);
    FakePushGateway.Push markerPush =
        gateway.awaitPush(push -> push.payloadJson().get("url").asText().equals(markerUrl));
    List<FakePushGateway.Push> all = gateway.pushes();
    assertThat(all).last().isEqualTo(markerPush);
    return all.subList(0, all.size() - 1);
  }
}
