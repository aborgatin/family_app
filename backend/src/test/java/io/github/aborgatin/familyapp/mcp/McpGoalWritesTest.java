package io.github.aborgatin.familyapp.mcp;

import static io.github.aborgatin.familyapp.mcp.McpClients.call;
import static io.github.aborgatin.familyapp.mcp.McpClients.error;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import io.github.aborgatin.familyapp.Browser;
import io.github.aborgatin.familyapp.FreshInstallation;
import io.github.aborgatin.familyapp.PostgresTestcontainer;
import io.github.aborgatin.familyapp.SyncRequests;
import io.github.aborgatin.familyapp.TestClock;
import io.github.aborgatin.familyapp.goals.GoalRowIds;
import io.modelcontextprotocol.client.McpSyncClient;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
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
 * The Goals write tools (spec #167 "Tools" Write, "Ids for writes"; ticket #177) called through the
 * MCP Java SDK's client: {@code check_in}, {@code rate_month}, {@code set_goal_value} and {@code
 * save_review_answers}, each one sync push as the Member, with the name-based ids the phone uses,
 * so both write the same row; and {@code add_items}, {@code update_item} on the Member's own Goal
 * lists. Today is Sunday 2026-12-20.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureMockMvc
@Import({PostgresTestcontainer.class, TestClock.Config.class})
class McpGoalWritesTest {

  /** The ids the phone gives (Python's {@code uuid.uuid5}), as in the shared case file. */
  static final UUID JOGGING = UUID.fromString("4ab10000-0000-4000-8000-000000000001");

  static final UUID JOGGING_DEC_10 = UUID.fromString("06f54217-69c3-5438-8178-25deb900269c");

  /** A Life area of Anna's; its December rating's id is the phone's (the shared case file). */
  static final UUID SPORT = UUID.fromString("5ea10000-0000-4000-8000-000000000001");

  static final UUID SPORT_DECEMBER = UUID.fromString("2a1b225d-a4cd-5c52-a6bf-02f46ca25b3c");

  /** A Number Goal from 90 to 80 kg, at 84. */
  private static final String NUMBER_FIELDS =
      "\"progressKind\":\"NUMBER\",\"start\":90,\"target\":80,\"current\":84,\"unit\":\"кг\"";

  private static final String ACTIONS = "/api/assistants/actions";

  @Autowired MockMvc mvc;
  @Autowired JdbcTemplate jdbc;
  @Autowired TestClock clock;
  @LocalServerPort int port;

  Browser anna;
  Browser boris;
  final List<McpSyncClient> clients = new ArrayList<>();

  @BeforeEach
  void annaAndBoris() throws Exception {
    FreshInstallation.reset(jdbc);
    clock.setToday(LocalDate.of(2026, 12, 20));
    anna = SyncRequests.bootstrapAnna(mvc);
    boris = SyncRequests.loginBoris(mvc, jdbc);
  }

  @AfterEach
  void closeClients() {
    clients.forEach(McpSyncClient::closeGracefully);
  }

  @Test
  void checkInIsTheSameRowThePhoneWritesForTheDay() throws Exception {
    annasJogging();
    McpSyncClient claude = assistantOf(anna);

    String answer =
        call(claude, "check_in", Map.of("habitId", JOGGING.toString(), "day", "2026-12-10"));

    assertThat(JsonPath.<String>read(answer, "$.checkIn.id")).isEqualTo(JOGGING_DEC_10.toString());
    assertThat(JsonPath.<String>read(answer, "$.checkIn.day")).isEqualTo("2026-12-10");
    assertThat(JsonPath.<String>read(answer, "$.habit.name")).isEqualTo("Бег");
    assertThat(SyncRequests.fields(anna, "check_in", JOGGING_DEC_10))
        .containsEntry("habitId", JOGGING.toString())
        .containsEntry("day", "2026-12-10");

    // The phone unchecks the day, then checks it in again offline: one row, the same id.
    SyncRequests.pushApplied(anna, SyncRequests.delete("check_in", JOGGING_DEC_10));
    call(claude, "check_in", Map.of("habitId", JOGGING.toString(), "day", "2026-12-10"));
    SyncRequests.pushApplied(
        anna,
        SyncRequests.upsert(
            "check_in",
            JOGGING_DEC_10,
            "{\"habitId\":\"%s\",\"day\":\"2026-12-10\"}".formatted(JOGGING)));

    assertThat(SyncRequests.changes(anna, "check_in"))
        .singleElement()
        .satisfies(
            change ->
                assertThat(change)
                    .containsEntry("id", JOGGING_DEC_10.toString())
                    .containsEntry("deleted", false));
    assertThat(summaries(anna))
        .containsExactly("Отметил «Бег» за 10 декабря", "Отметил «Бег» за 10 декабря");
  }

  @Test
  void checkInOfADayAlreadyCheckedInWritesNothingAndTodayIsTheDefault() throws Exception {
    annasJogging();
    McpSyncClient claude = assistantOf(anna);

    String first = call(claude, "check_in", Map.of("habitId", JOGGING.toString()));
    String again = call(claude, "check_in", Map.of("habitId", JOGGING.toString()));

    assertThat(JsonPath.<String>read(first, "$.checkIn.day")).isEqualTo("2026-12-20");
    assertThat(JsonPath.<Boolean>read(first, "$.alreadyCheckedIn")).isFalse();
    assertThat(JsonPath.<Integer>read(first, "$.habit.thisPeriod")).isEqualTo(1);
    assertThat(JsonPath.<Boolean>read(again, "$.alreadyCheckedIn")).isTrue();
    assertThat(SyncRequests.changes(anna, "check_in")).hasSize(1);
    assertThat(summaries(anna)).containsExactly("Отметил «Бег» за 20 декабря");
  }

  @Test
  void checkInOfADayTheAppDoesNotTakeIsDayOutOfRange() throws Exception {
    annasJogging();

    String refused =
        error(
            assistantOf(anna),
            "check_in",
            Map.of("habitId", JOGGING.toString(), "day", "2026-12-22"));
    assertThat(JsonPath.<String>read(refused, "$.code")).isEqualTo("check_in.day_out_of_range");
    assertThat(JsonPath.<String>read(refused, "$.message"))
        .isEqualTo("Отметить привычку можно только за прошедший день или сегодня.");
    assertThat(SyncRequests.changes(anna, "check_in")).isEmpty();
    assertThat(summaries(anna)).isEmpty();
  }

  @Test
  void rateMonthIsTheSameRowThePhoneWritesForTheMonth() throws Exception {
    annasJogging();
    UUID money = UUID.randomUUID();
    SyncRequests.pushApplied(
        anna,
        SyncRequests.upsert("life_area", SPORT, "{\"name\":\"Спорт\",\"position\":0.5}"),
        SyncRequests.upsert("life_area", money, "{\"name\":\"Деньги\",\"position\":0.7}"),
        SyncRequests.upsert(
            "area_rating",
            SPORT_DECEMBER,
            "{\"lifeAreaId\":\"%s\",\"month\":\"2026-12\",\"value\":6}".formatted(SPORT)));
    McpSyncClient claude = assistantOf(anna);

    String review =
        call(
            claude,
            "rate_month",
            Map.of(
                "month",
                "2026-12",
                "ratings",
                List.of(
                    Map.of("lifeAreaId", SPORT.toString(), "value", 8),
                    Map.of("lifeAreaId", money.toString(), "value", 5))));

    assertThat(JsonPath.<List<Integer>>read(review, "$.ratings[*].value")).containsExactly(8, 5);
    assertThat(SyncRequests.changes(anna, "area_rating")).hasSize(2);
    assertThat(SyncRequests.fields(anna, "area_rating", SPORT_DECEMBER)).containsEntry("value", 8);
    assertThat(summaries(anna)).containsExactly("Оценил декабрь: Спорт 8, Деньги 5");

    call(
        claude,
        "rate_month",
        Map.of(
            "month",
            "2026-11",
            "ratings",
            List.of(Map.of("lifeAreaId", SPORT.toString(), "value", 7))));
    assertThat(SyncRequests.changes(anna, "area_rating")).hasSize(3);
  }

  @Test
  void rateMonthTakesOnlyTheMonthJustEndedOrTheCurrentOneAndValuesFrom1To10() throws Exception {
    annasJogging();
    SyncRequests.pushApplied(
        anna, SyncRequests.upsert("life_area", SPORT, "{\"name\":\"Спорт\",\"position\":0.5}"));
    McpSyncClient claude = assistantOf(anna);

    for (String month : List.of("2026-10", "2027-01")) {
      assertThat(
              code(
                  claude,
                  "rate_month",
                  Map.of(
                      "month",
                      month,
                      "ratings",
                      List.of(Map.of("lifeAreaId", SPORT.toString(), "value", 8)))))
          .isEqualTo("area_rating.month_out_of_range");
    }
    String october =
        error(
            claude,
            "rate_month",
            Map.of(
                "month",
                "2026-10",
                "ratings",
                List.of(Map.of("lifeAreaId", SPORT.toString(), "value", 8))));
    assertThat(JsonPath.<String>read(october, "$.message"))
        .isEqualTo("Можно записать только текущий месяц или только что закончившийся.");
    assertThat(
            code(
                claude,
                "rate_month",
                Map.of(
                    "month",
                    "2026-12",
                    "ratings",
                    List.of(Map.of("lifeAreaId", SPORT.toString(), "value", 11)))))
        .isEqualTo("area_rating.value_out_of_range");
    assertThat(SyncRequests.changes(anna, "area_rating")).isEmpty();
    assertThat(summaries(anna)).isEmpty();
  }

  @Test
  void rateMonthAndSaveReviewAnswersTakeTheAppsMonthsWithItsDayOfLeeway() throws Exception {
    annasJogging();
    SyncRequests.pushApplied(
        anna, SyncRequests.upsert("life_area", SPORT, "{\"name\":\"Спорт\",\"position\":0.5}"));
    McpSyncClient claude = assistantOf(anna);
    clock.setToday(LocalDate.of(2026, 12, 1)); // A Member a day behind still writes October.

    call(
        claude,
        "rate_month",
        Map.of(
            "month",
            "2026-10",
            "ratings",
            List.of(Map.of("lifeAreaId", SPORT.toString(), "value", 7))));
    call(claude, "save_review_answers", Map.of("month", "2026-10", "worked", "Бег"));

    assertThat(SyncRequests.changes(anna, "area_rating")).hasSize(1);
    assertThat(SyncRequests.changes(anna, "monthly_review")).hasSize(1);
  }

  @Test
  void setGoalValueSetsANumberGoalsCurrentValueOnly() throws Exception {
    switchGoals(anna, true);
    UUID weight = UUID.randomUUID();
    UUID none = UUID.randomUUID();
    SyncRequests.pushApplied(
        anna,
        goal(weight, "Вес", NUMBER_FIELDS),
        goal(none, "Пианино", "\"progressKind\":\"NONE\""));
    McpSyncClient claude = assistantOf(anna);

    String answer =
        call(claude, "set_goal_value", Map.of("goalId", weight.toString(), "current", 84.5));

    assertThat(JsonPath.<Map<String, Object>>read(answer, "$.goal.progress"))
        .containsEntry("value", 84.5)
        .containsEntry("percent", 55.0);
    assertThat(JsonPath.<String>read(answer, "$.goal.url"))
        .isEqualTo("https://localhost/goals/" + weight);
    assertThat(SyncRequests.fields(anna, "goal", weight))
        .containsEntry("current", 84.5)
        .containsEntry("target", 80.0);
    assertThat(summaries(anna)).containsExactly("Записал «Вес»: 84,5 кг");

    String refused =
        error(claude, "set_goal_value", Map.of("goalId", none.toString(), "current", 3));
    assertThat(JsonPath.<String>read(refused, "$.code")).isEqualTo("goal.not_number");
    assertThat(JsonPath.<Map<String, Object>>read(refused, "$.params"))
        .containsEntry("goalId", none.toString());
    assertThat(JsonPath.<String>read(refused, "$.message")).startsWith("У этой цели нет числа");
    assertThat(SyncRequests.fields(anna, "goal", none)).containsEntry("current", null);
  }

  @Test
  void saveReviewAnswersIsTheSameRowThePhoneWritesAndChangesOnlyTheGivenAnswers() throws Exception {
    switchGoals(anna, true);
    UUID annaId = UUID.fromString(SyncRequests.memberId(anna));
    UUID december = GoalRowIds.monthlyReview(annaId, YearMonth.of(2026, 12));
    SyncRequests.pushApplied(
        anna,
        SyncRequests.upsert(
            "monthly_review",
            december,
            "{\"month\":\"2026-12\",\"worked\":\"Бегала\",\"didnt\":\"Сон\"}"));
    McpSyncClient claude = assistantOf(anna);

    String review =
        McpClients.callRaw(
            port,
            McpClients.claudeTokenOf(mvc, anna),
            "save_review_answers",
            "{\"month\":\"2026-12\",\"didnt\":null,\"focus\":\"Испанский\"}");

    assertThat(JsonPath.<Map<String, Object>>read(review, "$.answers"))
        .containsEntry("worked", "Бегала")
        .containsEntry("didnt", null)
        .containsEntry("focus", "Испанский");
    assertThat(SyncRequests.changes(anna, "monthly_review")).hasSize(1);
    assertThat(SyncRequests.fields(anna, "monthly_review", december))
        .containsEntry("focus", "Испанский");
    assertThat(summaries(anna)).containsExactly("Записал итоги декабря");
    assertThat(code(claude, "save_review_answers", Map.of("month", "2026-10", "worked", "Всё")))
        .isEqualTo("area_rating.month_out_of_range");
  }

  @Test
  void everyGoalsWriteIsGoalsDisabledWhileTheSwitchIsOff() throws Exception {
    annasJogging();
    UUID weight = UUID.randomUUID();
    SyncRequests.pushApplied(
        anna,
        SyncRequests.upsert("life_area", SPORT, "{\"name\":\"Спорт\",\"position\":0.5}"),
        goal(weight, "Вес", NUMBER_FIELDS));
    switchGoals(anna, false);
    McpSyncClient claude = assistantOf(anna);

    Map<String, Map<String, Object>> calls =
        Map.of(
            "check_in",
            Map.of("habitId", JOGGING.toString()),
            "rate_month",
            Map.of(
                "month",
                "2026-12",
                "ratings",
                List.of(Map.of("lifeAreaId", SPORT.toString(), "value", 8))),
            "set_goal_value",
            Map.of("goalId", weight.toString(), "current", 83),
            "save_review_answers",
            Map.of("month", "2026-12", "worked", "Бег"));
    calls.forEach(
        (tool, arguments) ->
            assertThat(code(claude, tool, arguments)).as(tool).isEqualTo("goals.disabled"));

    switchGoals(anna, true);
    assertThat(SyncRequests.changes(anna, "check_in")).isEmpty();
    assertThat(SyncRequests.changes(anna, "area_rating")).isEmpty();
    assertThat(SyncRequests.changes(anna, "monthly_review")).isEmpty();
    assertThat(SyncRequests.fields(anna, "goal", weight)).containsEntry("current", 84.0);
    assertThat(summaries(anna)).isEmpty();
  }

  @Test
  void noToolCreatesOrChangesGoalsHabitsOrLifeAreas() throws Exception {
    assertThat(assistantOf(anna).listTools().tools())
        .extracting(tool -> tool.name())
        .contains("check_in", "rate_month", "set_goal_value", "save_review_answers")
        .noneMatch(name -> name.matches(".*(create|update|delete)_(goal|habit|life_area).*"));
  }

  @Test
  void addItemsAndUpdateItemWriteTheMembersOwnGoalListWhileGoalsIsOn() throws Exception {
    switchGoals(anna, true);
    UUID goal = UUID.randomUUID();
    UUID steps = UUID.randomUUID();
    SyncRequests.pushApplied(anna, goal(goal, "Испанский", "\"progressKind\":\"BY_TASKS\""));
    SyncRequests.pushApplied(anna, goalList(steps, goal));
    McpSyncClient claude = assistantOf(anna);
    String overview = call(claude, "get_goals_overview", Map.of());
    assertThat(JsonPath.<String>read(overview, "$.goals[0].listId")).isEqualTo(steps.toString());

    String added =
        call(
            claude,
            "add_items",
            Map.of(
                "listId",
                steps.toString(),
                "items",
                List.of(
                    Map.of("name", "Уровень A2", "dueDate", "2027-03-31"),
                    Map.of("name", "Уровень B1", "dueDate", "2027-09-30"))));
    UUID a2 = UUID.fromString(JsonPath.read(added, "$.added[0].id"));
    clock.set(clock.instant().plusSeconds(60)); // The log is newest first.
    call(claude, "update_item", Map.of("itemId", a2.toString(), "done", true));

    assertThat(SyncRequests.fields(anna, "item", a2))
        .containsEntry("listId", steps.toString())
        .containsEntry("dueDate", "2027-03-31")
        .containsEntry("done", true)
        .containsEntry("repeat", null);
    assertThat(summaries(anna))
        .containsExactly("Отметил «Уровень A2» в «Испанский»", "Добавил 2 задачи в «Испанский»");

    switchGoals(anna, false);
    String off =
        error(
            claude,
            "add_items",
            Map.of("listId", steps.toString(), "items", List.of(Map.of("name", "Уровень B2"))));
    assertThat(JsonPath.<String>read(off, "$.code")).isEqualTo("goals.disabled");
    String offUpdate = error(claude, "update_item", Map.of("itemId", a2.toString(), "done", false));
    assertThat(JsonPath.<String>read(offUpdate, "$.code")).isEqualTo("goals.disabled");
    assertThat(SyncRequests.fields(anna, "item", a2)).containsEntry("done", true);
  }

  @Test
  void anotherMembersGoalsHabitsLifeAreasAndGoalListsAreNotFound() throws Exception {
    annasJogging();
    UUID number = UUID.randomUUID();
    UUID steps = UUID.randomUUID();
    SyncRequests.pushApplied(
        anna,
        SyncRequests.upsert("life_area", SPORT, "{\"name\":\"Спорт\",\"position\":0.5}"),
        goal(number, "Вес", NUMBER_FIELDS));
    SyncRequests.pushApplied(anna, goalList(steps, number));
    switchGoals(boris, true);
    McpSyncClient borisClaude = assistantOf(boris);

    assertThat(code(borisClaude, "check_in", Map.of("habitId", JOGGING.toString())))
        .isEqualTo("goals.not_found");
    assertThat(
            code(borisClaude, "set_goal_value", Map.of("goalId", number.toString(), "current", 80)))
        .isEqualTo("goals.not_found");
    assertThat(
            code(
                borisClaude,
                "rate_month",
                Map.of(
                    "month",
                    "2026-12",
                    "ratings",
                    List.of(Map.of("lifeAreaId", SPORT.toString(), "value", 3)))))
        .isEqualTo("goals.not_found");
    assertThat(
            code(
                borisClaude,
                "add_items",
                Map.of("listId", steps.toString(), "items", List.of(Map.of("name", "Чужое")))))
        .isEqualTo("list.not_found");

    assertThat(SyncRequests.changes(anna, "check_in")).isEmpty();
    assertThat(SyncRequests.changes(anna, "area_rating")).isEmpty();
    assertThat(SyncRequests.fields(anna, "goal", number)).containsEntry("current", 84.0);
    assertThat(summaries(boris)).isEmpty();
  }

  /** Anna's Goals switch on and her Habit «Бег», twice a week, with the phone's id. */
  private void annasJogging() throws Exception {
    switchGoals(anna, true);
    SyncRequests.pushApplied(
        anna,
        SyncRequests.upsert(
            "habit",
            JOGGING,
            "{\"name\":\"Бег\",\"period\":\"WEEK\",\"timesPerPeriod\":2,"
                + "\"createdOn\":\"2026-11-30\"}"));
  }

  /** A Goal of 2026, ACTIVE. */
  private static String goal(UUID id, String name, String fields) {
    return SyncRequests.upsert(
        "goal",
        id,
        "{\"year\":2026,\"name\":\"%s\",\"status\":\"ACTIVE\",%s}".formatted(name, fields));
  }

  /** The Goal list of the Goal. */
  private static String goalList(UUID id, UUID goalId) {
    return SyncRequests.upsert(
        "list",
        id,
        "{\"name\":\"Задачи\",\"kind\":\"TODO\",\"visibility\":\"PRIVATE\",\"goalId\":\"%s\"}"
            .formatted(goalId));
  }

  /** The error code of the tool's call, which must be an error. */
  private static String code(McpSyncClient client, String tool, Map<String, Object> arguments) {
    return JsonPath.read(error(client, tool, arguments), "$.code");
  }

  /** The Member's Assistant actions log, newest first: each row's summary. */
  private static List<String> summaries(Browser member) throws Exception {
    String page =
        member
            .get(ACTIONS)
            .andExpect(status().isOk())
            .andReturn()
            .getResponse()
            .getContentAsString();
    return JsonPath.read(page, "$.actions[*].summary");
  }

  private static void switchGoals(Browser member, boolean on) throws Exception {
    member
        .putJson("/api/goals/switch", "{\"enabled\":%s}".formatted(on))
        .andExpect(status().isOk());
  }

  private McpSyncClient assistantOf(Browser member) throws Exception {
    McpSyncClient client = McpClients.claudeOf(mvc, member, port);
    clients.add(client);
    return client;
  }
}
