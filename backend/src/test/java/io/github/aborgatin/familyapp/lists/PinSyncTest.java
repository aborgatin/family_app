package io.github.aborgatin.familyapp.lists;

import static io.github.aborgatin.familyapp.ListOperations.list;
import static io.github.aborgatin.familyapp.ListOperations.pin;
import static io.github.aborgatin.familyapp.SyncRequests.pushApplied;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import io.github.aborgatin.familyapp.Browser;
import io.github.aborgatin.familyapp.FreshInstallation;
import io.github.aborgatin.familyapp.PostgresTestcontainer;
import io.github.aborgatin.familyapp.SyncRequests;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

/**
 * Pins through the sync push and pull (spec #13 "Pin", ticket #214): a Member's own choice to show
 * a List on Home («Закреплённые»). Two {@code Browser}s play Anna's phone and Boris's phone; every
 * test starts with Anna's Shared list «Дом». The starting Pins of the migration are in {@code
 * PinMigrationTest}.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(PostgresTestcontainer.class)
class PinSyncTest {

  static final String TABLE = "pin";

  @Autowired MockMvc mvc;
  @Autowired JdbcTemplate jdbc;

  Browser anna;
  final UUID home = UUID.randomUUID();

  @BeforeEach
  void annaHasASharedTodoList() throws Exception {
    FreshInstallation.reset(jdbc);
    anna = SyncRequests.bootstrapAnna(mvc);
    pushApplied(anna, list(home, "Дом", "TODO", "SHARED"));
  }

  @Test
  void aPinReachesOnlyItsOwnMembersPull() throws Exception {
    Browser boris = SyncRequests.loginBoris(mvc, jdbc);
    UUID annasPin = UUID.randomUUID();
    long before = SyncRequests.version(SyncRequests.pull(boris, 0));

    pushApplied(anna, pin(annasPin, home));

    assertThat(SyncRequests.fields(SyncRequests.loginAnna(mvc), TABLE, annasPin))
        .isEqualTo(Map.of("listId", home.toString()));
    assertThat(SyncRequests.change(boris, before, TABLE, annasPin)).isNull();
    assertThat(SyncRequests.change(boris, 0, TABLE, annasPin)).isNull();
  }

  @Test
  void anOwnPrivateListAChildListAndAGoalListMayBePinned() throws Exception {
    UUID own = UUID.randomUUID();
    UUID masha = UUID.randomUUID();
    UUID school = UUID.randomUUID();
    UUID marathon = GoalListsSyncTest.goal(anna, "Марафон");
    UUID steps = UUID.randomUUID();
    pushApplied(
        anna,
        list(own, "Моё", "TODO", "PRIVATE"),
        SyncRequests.upsert("child", masha, "{\"name\":\"Маша\",\"color\":\"coral\"}"),
        SyncRequests.upsert(
            "list",
            school,
            "{\"name\":\"Школа\",\"kind\":\"TODO\",\"visibility\":\"SHARED\",\"childId\":\"%s\"}"
                .formatted(masha)),
        GoalListsSyncTest.goalList(steps, marathon));
    UUID[] pins = {UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID()};

    SyncRequests.push(anna, pin(pins[0], own), pin(pins[1], school), pin(pins[2], steps))
        .andExpect(jsonPath("$.results[*].status", contains("applied", "applied", "applied")));

    assertThat(SyncRequests.fields(anna, TABLE, pins[0])).containsEntry("listId", own.toString());
    assertThat(SyncRequests.fields(anna, TABLE, pins[1]))
        .containsEntry("listId", school.toString());
    assertThat(SyncRequests.fields(anna, TABLE, pins[2])).containsEntry("listId", steps.toString());
  }

  @Test
  void anUnknownListOrAnotherMembersPrivateOneCannotBePinned() throws Exception {
    Browser boris = SyncRequests.loginBoris(mvc, jdbc);
    UUID borisOwn = UUID.randomUUID();
    pushApplied(boris, list(borisOwn, "Секрет", "TODO", "PRIVATE"));
    UUID pinOfOthers = UUID.randomUUID();
    UUID pinOfUnknown = UUID.randomUUID();

    SyncRequests.push(
            anna,
            pin(pinOfOthers, borisOwn),
            pin(pinOfUnknown, UUID.randomUUID()),
            SyncRequests.upsert(TABLE, UUID.randomUUID(), "{}"),
            SyncRequests.upsert(TABLE, UUID.randomUUID(), "{\"listId\":\"дом\"}"))
        .andExpect(
            jsonPath(
                "$.results[*].status", contains("rejected", "rejected", "rejected", "rejected")))
        .andExpect(
            jsonPath(
                "$.results[*].code",
                contains(
                    "list.not_found", "list.not_found", "validation.failed", "validation.failed")))
        .andExpect(jsonPath("$.results[0].params.listId").value(borisOwn.toString()))
        .andExpect(
            jsonPath("$.results[2].params.errors[?(@.field=='listId')].code").value("required"))
        .andExpect(
            jsonPath("$.results[3].params.errors[?(@.field=='listId')].code")
                .value("value.invalid"));

    assertThat(SyncRequests.fields(anna, TABLE, pinOfOthers)).isNull();
    assertThat(SyncRequests.fields(anna, TABLE, pinOfUnknown)).isNull();
  }

  @Test
  void unpinningDeletesThePinAndItsMemberPullsATombstone() throws Exception {
    UUID annasPin = UUID.randomUUID();
    pushApplied(anna, pin(annasPin, home));
    long pinned = SyncRequests.version(SyncRequests.pull(anna, 0));

    pushApplied(anna, SyncRequests.delete(TABLE, annasPin));

    assertThat(SyncRequests.change(anna, pinned, TABLE, annasPin))
        .containsEntry("deleted", true)
        .doesNotContainKey("fields");
    SyncRequests.push(anna, pin(annasPin, home), SyncRequests.delete(TABLE, annasPin))
        .andExpect(jsonPath("$.results[*].status", contains("ignored", "ignored")));
  }

  @Test
  void aPinNeverChanges() throws Exception {
    UUID annasPin = UUID.randomUUID();
    UUID garden = UUID.randomUUID();
    pushApplied(anna, list(garden, "Дача", "TODO", "SHARED"));
    pushApplied(anna, pin(annasPin, home));
    long pinned = SyncRequests.version(SyncRequests.pull(anna, 0));

    // Pushed again, as an Outbox does after a lost answer, and even carrying another List.
    pushApplied(anna, pin(annasPin, home), pin(annasPin, garden));

    assertThat(SyncRequests.change(anna, pinned, TABLE, annasPin)).isNull();
    assertThat(SyncRequests.fields(anna, TABLE, annasPin)).containsEntry("listId", home.toString());
  }

  @Test
  void anotherMembersPinIsUnknownToThePush() throws Exception {
    Browser boris = SyncRequests.loginBoris(mvc, jdbc);
    UUID annasPin = UUID.randomUUID();
    pushApplied(anna, pin(annasPin, home));

    SyncRequests.push(boris, pin(annasPin, home), SyncRequests.delete(TABLE, annasPin))
        .andExpect(jsonPath("$.results[*].status", contains("rejected", "rejected")))
        .andExpect(jsonPath("$.results[*].code", contains("pin.not_found", "pin.not_found")))
        .andExpect(jsonPath("$.results[0].params.pinId").value(annasPin.toString()));

    assertThat(SyncRequests.fields(anna, TABLE, annasPin)).containsEntry("listId", home.toString());
  }

  @Test
  void aDeletedListTakesItsPinsAndPinningItLaterIsIgnored() throws Exception {
    Browser boris = SyncRequests.loginBoris(mvc, jdbc);
    UUID own = UUID.randomUUID();
    UUID annasPin = UUID.randomUUID();
    UUID borisPin = UUID.randomUUID();
    UUID ownPin = UUID.randomUUID();
    pushApplied(anna, list(own, "Моё", "TODO", "PRIVATE"));
    pushApplied(anna, pin(annasPin, home), pin(ownPin, own));
    pushApplied(boris, pin(borisPin, home));
    long annaPinned = SyncRequests.version(SyncRequests.pull(anna, 0));
    long borisPinned = SyncRequests.version(SyncRequests.pull(boris, 0));

    pushApplied(anna, SyncRequests.delete("list", home), SyncRequests.delete("list", own));

    assertThat(SyncRequests.change(anna, annaPinned, TABLE, annasPin))
        .containsEntry("deleted", true);
    assertThat(SyncRequests.change(anna, annaPinned, TABLE, ownPin)).containsEntry("deleted", true);
    assertThat(SyncRequests.change(boris, borisPinned, TABLE, borisPin))
        .containsEntry("deleted", true);
    SyncRequests.push(boris, pin(UUID.randomUUID(), home))
        .andExpect(jsonPath("$.results[*].status", contains("ignored")));
  }

  @Test
  void aListMadePrivateKeepsTheOtherMembersPin() throws Exception {
    Browser boris = SyncRequests.loginBoris(mvc, jdbc);
    UUID borisPin = UUID.randomUUID();
    pushApplied(boris, pin(borisPin, home));
    long borisPinned = SyncRequests.version(SyncRequests.pull(boris, 0));

    pushApplied(anna, SyncRequests.upsert("list", home, "{\"visibility\":\"PRIVATE\"}"));

    assertThat(SyncRequests.change(boris, borisPinned, TABLE, borisPin)).isNull();
    assertThat(SyncRequests.fields(boris, TABLE, borisPin))
        .containsEntry("listId", home.toString());
  }

  @Test
  void theFirstMemberStartsWithSupermarketAndPharmacyPinned() throws Exception {
    assertThat(pinnedListNames(anna)).containsExactlyInAnyOrder("Супермаркет", "Аптека");
  }

  @Test
  void aMemberJoiningByInviteStartsWithTheSharedShoppingListsPinned() throws Exception {
    UUID clothes = UUID.randomUUID();
    UUID annasOwn = UUID.randomUUID();
    UUID gone = UUID.randomUUID();
    pushApplied(
        anna,
        list(clothes, "Одежда", "SHOPPING", "SHARED"),
        list(annasOwn, "Моё", "SHOPPING", "PRIVATE"),
        list(gone, "Старое", "SHOPPING", "SHARED"));
    pushApplied(anna, SyncRequests.delete("list", gone));

    Browser boris = joinByInvite();

    assertThat(pinnedListNames(boris)).containsExactlyInAnyOrder("Супермаркет", "Аптека", "Одежда");
    assertThat(pinnedListNames(anna)).containsExactlyInAnyOrder("Супермаркет", "Аптека");
  }

  /** Boris accepts Anna's Invite on a new device and is logged in there. */
  private Browser joinByInvite() throws Exception {
    MvcResult created = anna.post("/api/invites").andExpect(status().isCreated()).andReturn();
    String url = JsonPath.read(created.getResponse().getContentAsString(), "$.url");
    Browser boris = new Browser(mvc);
    boris.openApp();
    boris
        .postJson(
            "/api/invites/by-token/" + url.substring(url.lastIndexOf('/') + 1) + "/accept",
            """
            {"email":"boris@example.com","password":"boris-pass","displayName":"Борис",
             "grammaticalGender":"MASCULINE"}
            """)
        .andExpect(status().isCreated());
    return boris;
  }

  /** The names of the Lists the Member's own Pins point at, from a first sync. */
  private static List<String> pinnedListNames(Browser device) throws Exception {
    List<Map<String, Object>> lists = SyncRequests.changes(device, "list");
    return SyncRequests.changes(device, TABLE).stream()
        .filter(pin -> !Boolean.TRUE.equals(pin.get("deleted")))
        .map(pin -> fieldsOf(pin).get("listId"))
        .map(
            listId ->
                lists.stream()
                    .filter(list -> !Boolean.TRUE.equals(list.get("deleted")))
                    .filter(list -> list.get("id").equals(listId))
                    .map(list -> (String) fieldsOf(list).get("name"))
                    .findFirst()
                    .orElseThrow())
        .toList();
  }

  @SuppressWarnings("unchecked")
  private static Map<String, Object> fieldsOf(Map<String, Object> change) {
    return (Map<String, Object>) change.get("fields");
  }
}
