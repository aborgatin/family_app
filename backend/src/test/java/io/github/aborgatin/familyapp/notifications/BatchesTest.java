package io.github.aborgatin.familyapp.notifications;

import static io.github.aborgatin.familyapp.FakePushGateway.json;
import static io.github.aborgatin.familyapp.ListOperations.add;
import static io.github.aborgatin.familyapp.ListOperations.list;
import static io.github.aborgatin.familyapp.SyncRequests.push;
import static io.github.aborgatin.familyapp.SyncRequests.pushApplied;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import io.github.aborgatin.familyapp.Browser;
import io.github.aborgatin.familyapp.FakePushGateway;
import io.github.aborgatin.familyapp.FreshInstallation;
import io.github.aborgatin.familyapp.ListOperations;
import io.github.aborgatin.familyapp.PostgresTestcontainer;
import io.github.aborgatin.familyapp.PushDevices;
import io.github.aborgatin.familyapp.SyncRequests;
import io.github.aborgatin.familyapp.TestClock;
import io.github.aborgatin.familyapp.lists.ItemAssigned;
import io.github.aborgatin.familyapp.sync.Write;
import io.github.aborgatin.familyapp.sync.Writes;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * Notifications (spec #104 "Pending Batches", "Sending a Batch"; ticket #109): a Member's changes
 * to a List are gathered into one Batch, sent by the scheduler step once they paused for 2 minutes
 * or 10 minutes after the first one, to every other Member who sees the List. Members act through
 * the sync push; pushes are observed on the fake gateway.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import({
  PostgresTestcontainer.class,
  TestClock.Config.class,
  FakePushGateway.Config.class,
  BatchesTest.FailingCommits.class
})
class BatchesTest {

  static final String ANNA_PHONE = "https://web.push.apple.com/anna-phone";
  static final String BORIS_PHONE = "https://web.push.apple.com/boris-phone";

  @Autowired MockMvc mvc;
  @Autowired JdbcTemplate jdbc;
  @Autowired FakePushGateway gateway;
  @Autowired TestClock clock;
  @Autowired SchedulerStep step;
  @Autowired FailingCommits failingCommits;
  @Autowired Writes writes;

  Browser anna;
  Browser boris;
  final UUID home = UUID.randomUUID();

  @BeforeEach
  void annaAndBorisShareATodoList() throws Exception {
    FreshInstallation.reset(jdbc);
    gateway.reset();
    clock.set(Instant.now());
    anna = SyncRequests.bootstrapAnna(mvc);
    boris = SyncRequests.loginBoris(mvc, jdbc);
    for (Browser device : new Browser[] {anna, boris}) {
      PushDevices.switchNotifications(device, true);
    }
    PushDevices.subscribe(anna, ANNA_PHONE).andExpect(status().isNoContent());
    PushDevices.subscribe(boris, BORIS_PHONE).andExpect(status().isNoContent());
    pushApplied(anna, list(home, "Дом", "TODO", "SHARED"));
    step.run(); // nothing is pending yet
  }

  @Test
  void anItemAddedByTheOtherMemberIsSentOnceTheyPausedForTwoMinutes() throws Exception {
    pushApplied(boris, add(UUID.randomUUID(), home, "Починить кран"));

    later(Duration.ofSeconds(119));
    assertThat(gateway.pushes()).isEmpty();

    later(Duration.ofSeconds(1));
    assertThat(gateway.pushes()).hasSize(1);
    FakePushGateway.Push sent = gateway.pushes().get(0);
    assertThat(sent.endpoint()).isEqualTo(ANNA_PHONE);
    assertThat(sent.payloadJson())
        .isEqualTo(
            json(
                """
            {"type":"notification","actorName":"Борис","actorGrammaticalGender":"MASCULINE",\
            "listName":"Дом","listKind":"TODO","itemNames":["Починить кран"],"addedCount":1,\
            "assignedCount":0,"assignedItemName":null,"url":"/lists/%s"}"""
                    .formatted(home)));
    assertThat(sent.ttl()).isEqualTo(Duration.ofHours(24));
    assertThat(sent.urgency()).isEqualTo(Urgency.NORMAL);

    later(Duration.ofMinutes(5));
    assertThat(gateway.pushes()).hasSize(1);
  }

  @Test
  void aRecipesIngredientsAreSentAsAnyItems() throws Exception {
    UUID groceries = UUID.randomUUID();
    pushApplied(anna, list(groceries, "Супермаркет", "SHOPPING", "SHARED"));

    // What «В покупки» pushes (#255): what it learned is usually at home, then the Items.
    pushApplied(
        boris,
        SyncRequests.upsert(
            "usually_at_home",
            UUID.fromString("84faa158-40b3-587a-8b61-757827a0a823"),
            "{\"name\":\"чечевица\",\"atHome\":true}"),
        add(UUID.randomUUID(), groceries, "Лук"),
        add(UUID.randomUUID(), groceries, "Говядина"));
    later(Duration.ofMinutes(2));

    assertThat(gateway.pushes()).hasSize(1);
    assertThat(payload(0).get("itemNames"))
        .extracting(JsonNode::asText)
        .containsExactly("Лук", "Говядина");
    assertThat(payload(0).get("addedCount").asInt()).isEqualTo(2);
  }

  @Test
  void aBusyMemberIsStillSentTenMinutesAfterTheirFirstChange() throws Exception {
    for (int i = 1; i <= 6; i++) {
      pushApplied(boris, add(UUID.randomUUID(), home, "Дело " + i));
      later(Duration.ofSeconds(90));
    }
    assertThat(gateway.pushes()).isEmpty(); // 9 minutes in, never quiet for 2

    pushApplied(boris, add(UUID.randomUUID(), home, "Дело 7"));
    later(Duration.ofSeconds(60));

    assertThat(gateway.pushes()).hasSize(1);
    assertThat(payload(0).get("addedCount").asInt()).isEqualTo(7);
  }

  @Test
  void manyItemsAddedInARowAreOneNotificationNamingTheFirstThree() throws Exception {
    pushApplied(
        boris,
        add(UUID.randomUUID(), home, "Молоко"),
        add(UUID.randomUUID(), home, "Хлеб"),
        add(UUID.randomUUID(), home, "Сыр"));
    later(Duration.ofSeconds(60));
    pushApplied(boris, add(UUID.randomUUID(), home, "Масло"), add(UUID.randomUUID(), home, "Яйца"));

    later(Duration.ofMinutes(2));

    assertThat(gateway.endpoints()).containsExactly(ANNA_PHONE);
    assertThat(payload(0).get("itemNames")).isEqualTo(json("[\"Молоко\",\"Хлеб\",\"Сыр\"]"));
    assertThat(payload(0).get("addedCount").asInt()).isEqualTo(5);
  }

  @Test
  void ownChangesNeverNotifyTheActor() throws Exception {
    pushApplied(anna, add(UUID.randomUUID(), home, "Полить цветы"));

    later(Duration.ofMinutes(2));

    assertThat(gateway.endpoints()).containsExactly(BORIS_PHONE);
    assertThat(payload(0).get("actorName").asText()).isEqualTo("Анна");
    assertThat(payload(0).get("actorGrammaticalGender").asText()).isEqualTo("FEMININE");
  }

  @Test
  void nothingIsSentForAPrivateList() throws Exception {
    UUID mine = UUID.randomUUID();
    pushApplied(
        boris, list(mine, "Моё", "TODO", "PRIVATE"), add(UUID.randomUUID(), mine, "Секрет"));
    // Boris adds to Anna's Shared list, and she makes it Private before it is sent.
    pushApplied(boris, add(UUID.randomUUID(), home, "Починить кран"));
    pushApplied(anna, SyncRequests.upsert("list", home, "{\"visibility\":\"PRIVATE\"}"));

    later(Duration.ofMinutes(2));

    assertThat(gateway.pushes()).isEmpty();
  }

  @Test
  void keepingBoughtInPlaceIsAListChangeAndNotifiesNobody() throws Exception {
    UUID gifts = UUID.randomUUID();
    pushApplied(anna, list(gifts, "Подарки", "SHOPPING", "SHARED"));
    pushApplied(anna, add(UUID.randomUUID(), gifts, "Шарф")); // a Notification names Items
    later(Duration.ofMinutes(10));
    gateway.reset();

    pushApplied(boris, ListOperations.keepBoughtInPlace(gifts, true));
    later(Duration.ofMinutes(10));

    assertThat(gateway.pushes()).isEmpty();
  }

  @Test
  void aChildListCountsAsShared() throws Exception {
    UUID masha = UUID.randomUUID();
    UUID school = UUID.randomUUID();
    pushApplied(
        anna,
        SyncRequests.upsert("child", masha, "{\"name\":\"Маша\",\"color\":\"coral\"}"),
        SyncRequests.upsert(
            "list",
            school,
            "{\"name\":\"Школа\",\"kind\":\"TODO\",\"visibility\":\"SHARED\",\"childId\":\"%s\"}"
                .formatted(masha)));

    pushApplied(boris, add(UUID.randomUUID(), school, "Купить тетради"));
    later(Duration.ofMinutes(2));

    assertThat(gateway.endpoints()).containsExactly(ANNA_PHONE);
    assertThat(payload(0).get("listName").asText()).isEqualTo("Школа");
  }

  @Test
  void itemsDeletedBeforeSendingAreLeftOutAndNothingIsSentWhenAllAreGone() throws Exception {
    UUID milk = UUID.randomUUID();
    UUID bread = UUID.randomUUID();
    UUID cheese = UUID.randomUUID();
    pushApplied(
        boris,
        add(milk, home, "Молоко"),
        add(bread, home, "Хлеб"),
        add(cheese, home, "Сыр"),
        ListOperations.done(cheese, true),
        SyncRequests.delete("item", bread));

    later(Duration.ofMinutes(2));

    assertThat(payload(0).get("itemNames")).isEqualTo(json("[\"Молоко\",\"Сыр\"]"));
    assertThat(payload(0).get("addedCount").asInt()).isEqualTo(2);

    gateway.reset();
    UUID typo = UUID.randomUUID();
    pushApplied(boris, add(typo, home, "Мролоко"), SyncRequests.delete("item", typo));
    later(Duration.ofMinutes(2));
    assertThat(gateway.pushes()).isEmpty();
  }

  @Test
  void assigningAnItemToTheOtherMemberNotifiesThem() throws Exception {
    UUID tap = UUID.randomUUID();
    pushApplied(anna, add(tap, home, "Починить кран"));
    later(Duration.ofMinutes(2));
    gateway.reset();

    pushApplied(boris, assign(tap, annaId()));
    later(Duration.ofMinutes(2));

    assertThat(gateway.endpoints()).containsExactly(ANNA_PHONE);
    assertThat(payload(0).get("itemNames")).isEqualTo(json("[]"));
    assertThat(payload(0).get("addedCount").asInt()).isZero();
    assertThat(payload(0).get("assignedCount").asInt()).isEqualTo(1);
    assertThat(payload(0).get("assignedItemName").asText()).isEqualTo("Починить кран");
  }

  @Test
  void itemsAddedAndAssignedInOneGoAreOneNotification() throws Exception {
    pushApplied(
        boris,
        add(UUID.randomUUID(), home, "Купить подарок"),
        SyncRequests.upsert(
            "item",
            UUID.randomUUID(),
            "{\"listId\":\"%s\",\"text\":\"Позвонить маме\",\"assigneeId\":\"%s\"}"
                .formatted(home, annaId())),
        SyncRequests.upsert(
            "item",
            UUID.randomUUID(),
            "{\"listId\":\"%s\",\"text\":\"Записаться к врачу\",\"assigneeId\":\"%s\"}"
                .formatted(home, annaId())));

    later(Duration.ofMinutes(2));

    assertThat(gateway.endpoints()).containsExactly(ANNA_PHONE);
    assertThat(payload(0).get("addedCount").asInt()).isEqualTo(3);
    assertThat(payload(0).get("assignedCount").asInt()).isEqualTo(2);
    assertThat(payload(0).get("assignedItemName").isNull()).isTrue();
  }

  @Test
  void anAssignmentMovedAwayBeforeSendingIsLeftOut() throws Exception {
    UUID tap = UUID.randomUUID();
    UUID gift = UUID.randomUUID();
    pushApplied(anna, add(tap, home, "Починить кран"), add(gift, home, "Купить подарок"));
    later(Duration.ofMinutes(2));
    gateway.reset();

    pushApplied(boris, assign(tap, annaId()), assign(gift, annaId()));
    pushApplied(boris, assign(tap, null), assign(gift, borisId()));
    later(Duration.ofMinutes(2));

    assertThat(gateway.pushes()).isEmpty();
  }

  @Test
  void anAssignmentPushedAgainIsNotSentAgain() throws Exception {
    UUID tap = UUID.randomUUID();
    pushApplied(anna, add(tap, home, "Починить кран"));
    later(Duration.ofMinutes(2));
    pushApplied(boris, assign(tap, annaId()));
    later(Duration.ofMinutes(2));
    gateway.reset();

    // Boris's device sends the same operation again (S3): the Assignee doesn't change.
    pushApplied(boris, assign(tap, annaId()));
    later(Duration.ofMinutes(2));

    assertThat(gateway.pushes()).isEmpty();
  }

  @Test
  void assigningYourselfIsNeverRecorded() throws Exception {
    UUID tap = UUID.randomUUID();
    pushApplied(anna, add(tap, home, "Починить кран"));
    later(Duration.ofMinutes(2));
    gateway.reset();

    pushApplied(boris, add(UUID.randomUUID(), home, "Купить лампочку"));
    later(Duration.ofSeconds(100));
    pushApplied(boris, assign(tap, borisId())); // not a change: the Batch stays quiet
    later(Duration.ofSeconds(20));

    assertThat(gateway.endpoints()).containsExactly(ANNA_PHONE);
    assertThat(payload(0).get("addedCount").asInt()).isEqualTo(1);
    assertThat(payload(0).get("assignedCount").asInt()).isZero();
  }

  @Test
  void aMemberWithTheSwitchOffGetsNothing() throws Exception {
    PushDevices.switchNotifications(anna, false);

    pushApplied(boris, add(UUID.randomUUID(), home, "Починить кран"));
    later(Duration.ofMinutes(2));

    assertThat(gateway.pushes()).isEmpty();
  }

  @Test
  void severalDueBatchesAreSeparatePushes() throws Exception {
    UUID shop = UUID.randomUUID();
    pushApplied(anna, list(shop, "Супермаркет", "SHOPPING", "SHARED"));
    later(Duration.ofMinutes(2));

    pushApplied(boris, add(UUID.randomUUID(), home, "Починить кран"));
    pushApplied(boris, add(UUID.randomUUID(), shop, "Молоко"));
    later(Duration.ofMinutes(2));

    assertThat(gateway.endpoints()).containsExactly(ANNA_PHONE, ANNA_PHONE);
    assertThat(
            List.of(
                payload(0).get("listName").asText() + " " + payload(0).get("listKind").asText(),
                payload(1).get("listName").asText() + " " + payload(1).get("listKind").asText()))
        .containsExactlyInAnyOrder("Дом TODO", "Супермаркет SHOPPING");
  }

  @Test
  void aPushThatThrowsCostsOnlyItselfAndTheStepSendsTheRest() throws Exception {
    pushApplied(anna, add(UUID.randomUUID(), home, "Купить хлеб"));
    pushApplied(boris, add(UUID.randomUUID(), home, "Починить кран"));
    gateway.throwOnNextSend();

    later(Duration.ofMinutes(2));

    assertThat(gateway.endpoints()).hasSize(1).containsAnyOf(ANNA_PHONE, BORIS_PHONE);
    later(Duration.ofMinutes(2));
    assertThat(gateway.endpoints()).hasSize(1); // the lost push is not retried
  }

  @Test
  void everyDeviceOfTheRecipientGetsItAndAGoneOneIsForgotten() throws Exception {
    String tablet = "https://web.push.apple.com/anna-tablet";
    Browser annaTablet = new Browser(mvc);
    annaTablet.openApp();
    annaTablet
        .postJson("/api/auth/login", "{\"email\":\"anna@example.com\",\"password\":\"secret123\"}")
        .andExpect(status().isOk());
    PushDevices.subscribe(annaTablet, tablet).andExpect(status().isNoContent());
    gateway.answer(tablet, PushResult.GONE);
    gateway.answer(ANNA_PHONE, PushResult.FAILED);

    pushApplied(boris, add(UUID.randomUUID(), home, "Починить кран"));
    later(Duration.ofMinutes(2));
    assertThat(gateway.endpoints()).containsExactlyInAnyOrder(ANNA_PHONE, tablet);

    gateway.reset();
    pushApplied(boris, add(UUID.randomUUID(), home, "Купить лампочку"));
    later(Duration.ofMinutes(2));
    // The failed push is not retried; the gone device gets nothing more.
    assertThat(gateway.endpoints()).containsExactly(ANNA_PHONE);
  }

  @Test
  void theNextOccurrenceOfARepeatingItemIsNeitherAddedNorAssigned() throws Exception {
    UUID trash = UUID.randomUUID();
    pushApplied(
        anna,
        SyncRequests.upsert(
            "item",
            trash,
            ("{\"listId\":\"%s\",\"text\":\"Вынести мусор\",\"dueDate\":\"%s\","
                    + "\"repeat\":\"WEEKLY\",\"assigneeId\":\"%s\"}")
                .formatted(home, LocalDate.ofInstant(clock.instant(), clock.getZone()), annaId())));
    later(Duration.ofMinutes(2));
    gateway.reset();

    pushApplied(boris, ListOperations.done(trash, true));
    later(Duration.ofMinutes(2));

    assertThat(gateway.pushes()).isEmpty();
  }

  @Test
  void anOperationRejectedForItsOwnInputRecordsNothing() throws Exception {
    push(
            boris,
            SyncRequests.upsert(
                "item",
                UUID.randomUUID(),
                "{\"listId\":\"%s\",\"text\":\"Починить кран\",\"assigneeId\":\"%s\"}"
                    .formatted(home, UUID.randomUUID())))
        .andExpect(jsonPath("$.results[0].status").value("rejected"));

    later(Duration.ofMinutes(10));

    assertThat(gateway.pushes()).isEmpty();
  }

  @Test
  void aPushRolledBackAfterItsEventWasRecordedRecordsNothing() throws Exception {
    UUID tap = UUID.randomUUID();
    pushApplied(anna, add(tap, home, "Починить кран"));
    later(Duration.ofMinutes(2));
    gateway.reset();

    pushApplied(boris, add(UUID.randomUUID(), home, "Купить лампочку"));
    later(Duration.ofSeconds(100));
    // The push fails as it commits, after the assignment was announced and recorded: the recording
    // rolls back with it, so the Batch stays quiet and is sent on time, without the assignment.
    failingCommits.failAssignments = true;
    push(boris, assign(tap, annaId())).andExpect(status().isInternalServerError());
    failingCommits.failAssignments = false;
    later(Duration.ofSeconds(20));

    assertThat(gateway.endpoints()).containsExactly(ANNA_PHONE);
    assertThat(payload(0).get("addedCount").asInt()).isEqualTo(1);
    assertThat(payload(0).get("assignedCount").asInt()).isZero();
  }

  @Test
  void aMutedListSendsNoAdditionsButAssignmentsStillArrive() throws Exception {
    pushApplied(anna, ListOperations.mute(UUID.randomUUID(), home));
    UUID gift = UUID.randomUUID();

    pushApplied(
        boris,
        add(UUID.randomUUID(), home, "Починить кран"),
        SyncRequests.upsert(
            "item",
            gift,
            "{\"listId\":\"%s\",\"text\":\"Купить подарок\",\"assigneeId\":\"%s\"}"
                .formatted(home, annaId())));
    later(Duration.ofMinutes(2));

    assertThat(gateway.endpoints()).containsExactly(ANNA_PHONE);
    assertThat(payload(0).get("itemNames")).isEqualTo(json("[]"));
    assertThat(payload(0).get("addedCount").asInt()).isZero();
    assertThat(payload(0).get("assignedCount").asInt()).isEqualTo(1);
    assertThat(payload(0).get("assignedItemName").asText()).isEqualTo("Купить подарок");
  }

  @Test
  void aBatchPendingWhenTheListIsMutedLosesItsAdditions() throws Exception {
    pushApplied(boris, add(UUID.randomUUID(), home, "Починить кран"));
    later(Duration.ofSeconds(60));

    pushApplied(anna, ListOperations.mute(UUID.randomUUID(), home));
    later(Duration.ofMinutes(2));

    assertThat(gateway.pushes()).isEmpty();
  }

  @Test
  void aMuteIsItsMembersOnlyAndUnmutingBringsAdditionsBack() throws Exception {
    UUID annasMute = UUID.randomUUID();
    pushApplied(anna, ListOperations.mute(annasMute, home));

    pushApplied(anna, add(UUID.randomUUID(), home, "Полить цветы"));
    later(Duration.ofMinutes(2));
    assertThat(gateway.endpoints()).containsExactly(BORIS_PHONE);

    gateway.reset();
    pushApplied(anna, SyncRequests.delete("mute", annasMute));
    pushApplied(boris, add(UUID.randomUUID(), home, "Починить кран"));
    later(Duration.ofMinutes(2));
    assertThat(gateway.endpoints()).containsExactly(ANNA_PHONE);
  }

  @Test
  void anAssistantsAdditionsAreOneNotificationSayingWhichAssistant() throws Exception {
    UUID shop = UUID.randomUUID();
    pushApplied(anna, list(shop, "Супермаркет", "SHOPPING", "SHARED"));
    List<Write> items = new ArrayList<>();
    for (String name : List.of("Молоко", "Хлеб", "Сыр", "Масло", "Яйца", "Чай", "Сахар")) {
      items.add(addition(shop, name));
    }

    writes.push(borisId(), "Claude", items);
    later(Duration.ofMinutes(2));

    assertThat(gateway.endpoints()).containsExactly(ANNA_PHONE);
    assertThat(gateway.pushes().get(0).payloadJson())
        .isEqualTo(
            json(
                """
            {"type":"notification","actorName":"Борис","actorGrammaticalGender":"MASCULINE",\
            "listName":"Супермаркет","listKind":"SHOPPING","itemNames":["Молоко","Хлеб","Сыр"],\
            "addedCount":7,"assignedCount":0,"assignedItemName":null,"via":"Claude",\
            "url":"/lists/%s"}"""
                    .formatted(shop)));
  }

  @Test
  void anAssignmentThroughAnAssistantSaysWhichAssistant() throws Exception {
    UUID tap = UUID.randomUUID();
    pushApplied(anna, add(tap, home, "Починить кран"));
    later(Duration.ofMinutes(2));
    gateway.reset();

    writes.push(
        borisId(),
        "ChatGPT",
        List.of(Write.upsert("item", tap, Map.of("assigneeId", annaId().toString()))));
    later(Duration.ofMinutes(2));

    assertThat(gateway.endpoints()).containsExactly(ANNA_PHONE);
    assertThat(payload(0).get("assignedItemName").asText()).isEqualTo("Починить кран");
    assertThat(payload(0).get("via").asText()).isEqualTo("ChatGPT");
  }

  @Test
  void aBatchWithMixedOriginsIsThroughTheLastAssistant() throws Exception {
    pushApplied(boris, add(UUID.randomUUID(), home, "Из приложения"));
    writes.push(borisId(), "Claude", List.of(addition(home, "Через Claude")));
    writes.push(borisId(), "ChatGPT", List.of(addition(home, "Через ChatGPT")));
    pushApplied(boris, add(UUID.randomUUID(), home, "Снова из приложения"));

    later(Duration.ofMinutes(2));

    assertThat(gateway.pushes()).hasSize(1);
    assertThat(payload(0).get("addedCount").asInt()).isEqualTo(4);
    assertThat(payload(0).get("via").asText()).isEqualTo("ChatGPT");
  }

  @Test
  void aBatchMadeInTheAppSaysNoAssistant() throws Exception {
    pushApplied(boris, add(UUID.randomUUID(), home, "Починить кран"));

    later(Duration.ofMinutes(2));

    assertThat(payload(0).has("via")).isFalse();
  }

  /** An Item added through an Assistant: a write as {@code sync.Writes} takes it. */
  static Write addition(UUID listId, String text) {
    return Write.upsert(
        "item", UUID.randomUUID(), Map.of("listId", listId.toString(), "text", text));
  }

  /**
   * Stands for a server fault that rolls a push back as it commits (a lost connection, a failed
   * constraint): when on, every push that assigns an Item fails.
   */
  @TestConfiguration(proxyBeanMethods = false)
  static class FailingCommits {

    volatile boolean failAssignments;

    @TransactionalEventListener(phase = TransactionPhase.BEFORE_COMMIT)
    void onItemAssigned(ItemAssigned event) {
      if (failAssignments) {
        throw new IllegalStateException("The push fails as it commits");
      }
    }
  }

  // --- helpers ---

  static String assign(UUID item, UUID assigneeId) {
    return SyncRequests.upsert(
        "item",
        item,
        assigneeId == null
            ? "{\"assigneeId\":null}"
            : "{\"assigneeId\":\"%s\"}".formatted(assigneeId));
  }

  UUID annaId() throws Exception {
    return UUID.fromString(SyncRequests.memberId(anna));
  }

  UUID borisId() throws Exception {
    return UUID.fromString(SyncRequests.memberId(boris));
  }

  /** The payload of the {@code n}th push. */
  JsonNode payload(int n) {
    return gateway.pushes().get(n).payloadJson();
  }

  /** Moves the clock on and runs the scheduler step, as the schedule would. */
  void later(Duration duration) {
    clock.set(clock.instant().plus(duration));
    step.run();
  }
}
