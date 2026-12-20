package io.github.aborgatin.familyapp.lists;

import static io.github.aborgatin.familyapp.ListOperations.add;
import static io.github.aborgatin.familyapp.ListOperations.list;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;

import io.github.aborgatin.familyapp.Browser;
import io.github.aborgatin.familyapp.FreshInstallation;
import io.github.aborgatin.familyapp.PostgresTestcontainer;
import io.github.aborgatin.familyapp.SyncRequests;
import java.time.Year;
import java.time.ZoneId;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

/**
 * Goal lists through the sync push and pull (spec #151; ticket #158): a Todo list tied to a Goal
 * for good, always Private, owned by the Goal's Member, its Items without a Repeat, and deleted
 * with the Goal. Who else sees it (nobody, not even a tombstone) is in {@code GoalsVisibilityTest}.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(PostgresTestcontainer.class)
class GoalListsSyncTest {

  @Autowired MockMvc mvc;
  @Autowired JdbcTemplate jdbc;

  Browser anna;
  Browser boris;
  UUID marathon;

  @BeforeEach
  void annaHasAGoal() throws Exception {
    FreshInstallation.reset(jdbc);
    anna = SyncRequests.bootstrapAnna(mvc);
    boris = SyncRequests.loginBoris(mvc, jdbc);
    marathon = goal(anna, "Марафон");
  }

  @Test
  void aGoalListReachesTheGoalsMemberWithItsGoal() throws Exception {
    UUID steps = UUID.randomUUID();

    SyncRequests.push(anna, goalList(steps, marathon))
        .andExpect(jsonPath("$.results[*].status", contains("applied")));

    assertThat(SyncRequests.fields(SyncRequests.loginAnna(mvc), "list", steps))
        .containsEntry("goalId", marathon.toString())
        .containsEntry("kind", "TODO")
        .containsEntry("visibility", "PRIVATE")
        .containsEntry("ownerId", SyncRequests.memberId(anna));
  }

  @Test
  void anOrdinaryListHasNoGoal() throws Exception {
    UUID chores = UUID.randomUUID();

    SyncRequests.pushApplied(anna, list(chores, "Дела", "TODO", "PRIVATE"));

    assertThat(SyncRequests.fields(anna, "list", chores)).containsEntry("goalId", null);
  }

  @Test
  void aGoalListIsAPrivateTodoListOnCreateAndLater() throws Exception {
    UUID shopping = UUID.randomUUID();
    UUID shared = UUID.randomUUID();
    UUID steps = UUID.randomUUID();

    SyncRequests.push(
            anna,
            goalList(shopping, marathon, "SHOPPING", "PRIVATE"),
            goalList(shared, marathon, "TODO", "SHARED"),
            goalList(steps, marathon),
            SyncRequests.upsert("list", steps, "{\"visibility\":\"SHARED\"}"))
        .andExpect(
            jsonPath(
                "$.results[*].status", contains("rejected", "rejected", "applied", "rejected")))
        .andExpect(jsonPath("$.results[0].code").value("list.goal_todo_only"))
        .andExpect(jsonPath("$.results[1].code").value("list.goal_private_only"))
        .andExpect(jsonPath("$.results[3].code").value("list.goal_private_only"));

    assertThat(SyncRequests.fields(anna, "list", shopping)).isNull();
    assertThat(SyncRequests.fields(anna, "list", shared)).isNull();
    assertThat(SyncRequests.fields(anna, "list", steps)).containsEntry("visibility", "PRIVATE");
  }

  @Test
  void aListsGoalNeverChanges() throws Exception {
    UUID halfMarathon = goal(anna, "Полумарафон");
    UUID steps = UUID.randomUUID();
    UUID chores = UUID.randomUUID();
    SyncRequests.pushApplied(
        anna, goalList(steps, marathon), list(chores, "Дела", "TODO", "PRIVATE"));

    SyncRequests.push(
            anna,
            SyncRequests.upsert("list", steps, "{\"goalId\":\"%s\"}".formatted(halfMarathon)),
            SyncRequests.upsert("list", steps, "{\"goalId\":null}"),
            SyncRequests.upsert("list", chores, "{\"goalId\":\"%s\"}".formatted(marathon)),
            SyncRequests.upsert(
                "list", steps, "{\"goalId\":\"%s\",\"name\":\"Шаги\"}".formatted(marathon)))
        .andExpect(
            jsonPath(
                "$.results[*].status", contains("rejected", "rejected", "rejected", "applied")))
        .andExpect(jsonPath("$.results[0].code").value("list.goal_immutable"))
        .andExpect(jsonPath("$.results[1].code").value("list.goal_immutable"))
        .andExpect(jsonPath("$.results[2].code").value("list.goal_immutable"));

    assertThat(SyncRequests.fields(anna, "list", steps))
        .containsEntry("goalId", marathon.toString())
        .containsEntry("name", "Шаги");
    assertThat(SyncRequests.fields(anna, "list", chores)).containsEntry("goalId", null);
  }

  @Test
  void aGoalListNeedsAGoalOfThePusher() throws Exception {
    UUID nobody = UUID.randomUUID();
    UUID unknownGoals = UUID.randomUUID();
    UUID annasGoals = UUID.randomUUID();

    SyncRequests.push(boris, goalList(unknownGoals, nobody), goalList(annasGoals, marathon))
        .andExpect(jsonPath("$.results[*].status", contains("rejected", "rejected")))
        .andExpect(jsonPath("$.results[0].code").value("list.goal_not_found"))
        .andExpect(jsonPath("$.results[0].params.goalId").value(nobody.toString()))
        .andExpect(jsonPath("$.results[1].code").value("list.goal_not_found"));

    assertThat(SyncRequests.fields(boris, "list", unknownGoals)).isNull();
    assertThat(SyncRequests.fields(boris, "list", annasGoals)).isNull();
    assertThat(SyncRequests.fields(anna, "list", annasGoals)).isNull();
  }

  @Test
  void aGoalListCreatedForAGoalDeletedMeanwhileIsIgnored() throws Exception {
    UUID steps = UUID.randomUUID();
    SyncRequests.pushApplied(anna, SyncRequests.delete("goal", marathon));

    SyncRequests.push(anna, goalList(steps, marathon))
        .andExpect(jsonPath("$.results[*].status", contains("ignored")));

    assertThat(SyncRequests.fields(anna, "list", steps)).isNull();
  }

  @Test
  void anItemOfAGoalListHasNoRepeat() throws Exception {
    UUID steps = UUID.randomUUID();
    UUID chores = UUID.randomUUID();
    UUID race = UUID.randomUUID();
    UUID run = UUID.randomUUID();
    UUID trash = UUID.randomUUID();
    SyncRequests.pushApplied(
        anna,
        goalList(steps, marathon),
        list(chores, "Дела", "TODO", "PRIVATE"),
        add(race, steps, "Записаться на забег"));

    SyncRequests.push(
            anna,
            repeating(run, steps, "Пробежка"),
            SyncRequests.upsert("item", race, "{\"dueDate\":\"2027-05-01\",\"repeat\":\"YEARLY\"}"),
            SyncRequests.upsert("item", race, "{\"dueDate\":\"2027-05-01\",\"repeat\":null}"),
            repeating(trash, chores, "Вынести мусор"))
        .andExpect(
            jsonPath("$.results[*].status", contains("rejected", "rejected", "applied", "applied")))
        .andExpect(jsonPath("$.results[0].code").value("goal_list.repeat_not_allowed"))
        .andExpect(jsonPath("$.results[1].code").value("goal_list.repeat_not_allowed"));

    assertThat(SyncRequests.fields(anna, "item", run)).isNull();
    assertThat(SyncRequests.fields(anna, "item", race))
        .containsEntry("dueDate", "2027-05-01")
        .containsEntry("repeat", null);
    assertThat(SyncRequests.fields(anna, "item", trash)).containsEntry("repeat", "WEEKLY");
  }

  @Test
  void deletingAGoalDeletesItsGoalListAndItsItems() throws Exception {
    UUID steps = UUID.randomUUID();
    UUID race = UUID.randomUUID();
    UUID chores = UUID.randomUUID();
    UUID trash = UUID.randomUUID();
    SyncRequests.pushApplied(
        anna,
        goalList(steps, marathon),
        add(race, steps, "Записаться на забег"),
        list(chores, "Дела", "TODO", "PRIVATE"),
        add(trash, chores, "Вынести мусор"));
    long before = SyncRequests.version(SyncRequests.pull(anna, 0));

    SyncRequests.pushApplied(anna, SyncRequests.delete("goal", marathon));

    assertThat(SyncRequests.change(anna, before, "list", steps)).containsEntry("deleted", true);
    assertThat(SyncRequests.change(anna, before, "item", race)).containsEntry("deleted", true);
    assertThat(SyncRequests.fields(anna, "list", chores)).isNotNull();
    assertThat(SyncRequests.fields(anna, "item", trash)).isNotNull();
  }

  /** Creates Anna's (or Boris's) NONE Goal of this year; returns its id. */
  static UUID goal(Browser member, String name) throws Exception {
    UUID id = UUID.randomUUID();
    SyncRequests.pushApplied(
        member,
        SyncRequests.upsert(
            "goal",
            id,
            """
            {"year":%d,"name":"%s","status":"ACTIVE","progressKind":"NONE"}
            """
                .formatted(Year.now(ZoneId.systemDefault()).getValue(), name)));
    return id;
  }

  /** Creates the Goal's Goal list, a Private Todo list, as the app does with the Goal. */
  public static String goalList(UUID id, UUID goalId) {
    return goalList(id, goalId, "TODO", "PRIVATE");
  }

  static String goalList(UUID id, UUID goalId, String kind, String visibility) {
    return SyncRequests.upsert(
        "list",
        id,
        "{\"name\":\"Задачи\",\"kind\":\"%s\",\"visibility\":\"%s\",\"goalId\":\"%s\"}"
            .formatted(kind, visibility, goalId));
  }

  private static String repeating(UUID id, UUID listId, String text) {
    return SyncRequests.upsert(
        "item",
        id,
        "{\"listId\":\"%s\",\"text\":\"%s\",\"dueDate\":\"2027-05-01\",\"repeat\":\"WEEKLY\"}"
            .formatted(listId, text));
  }
}
