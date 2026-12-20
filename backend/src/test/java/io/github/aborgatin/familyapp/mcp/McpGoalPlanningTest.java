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
import io.modelcontextprotocol.client.McpSyncClient;
import java.time.LocalDate;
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
 * An Assistant plans the year (#203): {@code create_goal}, {@code update_goal}, {@code
 * create_habit} and {@code update_habit}, called through the MCP Java SDK's client as the connected
 * Member. Each is one sync push, so the app's own rules apply. Today is Sunday 2026-12-20, so a
 * Goal may be of 2026 or 2027.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureMockMvc
@Import({PostgresTestcontainer.class, TestClock.Config.class})
class McpGoalPlanningTest {

  private static final String ACTIONS = "/api/assistants/actions";

  @Autowired MockMvc mvc;
  @Autowired JdbcTemplate jdbc;
  @Autowired TestClock clock;
  @LocalServerPort int port;

  Browser anna;
  Browser boris;
  McpClients clients;

  @BeforeEach
  void annaAndBoris() throws Exception {
    clients = new McpClients(mvc, port);
    FreshInstallation.reset(jdbc);
    clock.setToday(LocalDate.of(2026, 12, 20));
    anna = SyncRequests.bootstrapAnna(mvc);
    boris = SyncRequests.loginBoris(mvc, jdbc);
    McpClients.switchGoals(anna, true);
  }

  @AfterEach
  void closeClients() {
    clients.close();
  }

  @Test
  void createGoalPushesTheGoalAndItsGoalListTogether() throws Exception {
    Browser annasPhone = SyncRequests.loginAnna(mvc);
    long before = SyncRequests.version(SyncRequests.pull(annasPhone, 0));
    McpSyncClient claude = clients.assistantOf(anna);

    String answer =
        call(
            claude,
            "create_goal",
            Map.of(
                "year",
                2027,
                "name",
                " 80 силовых ",
                "why",
                "Спина",
                "progressKind",
                "number",
                "start",
                0,
                "target",
                80,
                "unit",
                "тренировок"));

    UUID goalId = UUID.fromString(JsonPath.read(answer, "$.goal.id"));
    UUID listId = UUID.fromString(JsonPath.read(answer, "$.goal.listId"));
    assertThat(JsonPath.<Boolean>read(answer, "$.existing")).isFalse();
    assertThat(JsonPath.<String>read(answer, "$.goal.name")).isEqualTo("80 силовых");
    assertThat(JsonPath.<String>read(answer, "$.goal.url")).endsWith("/goals/" + goalId);
    assertThat(JsonPath.<String>read(answer, "$.goal.status")).isEqualTo("active");

    // The phone pulls both from the one push: the Goal and its Goal list.
    assertThat(pulled(annasPhone, before, "goal", goalId))
        .containsEntry("year", 2027)
        .containsEntry("name", "80 силовых")
        .containsEntry("why", "Спина")
        .containsEntry("status", "ACTIVE")
        .containsEntry("progressKind", "NUMBER")
        .containsEntry("start", 0.0)
        .containsEntry("current", 0.0)
        .containsEntry("target", 80.0)
        .containsEntry("unit", "тренировок");
    assertThat(pulled(annasPhone, before, "list", listId))
        .containsEntry("goalId", goalId.toString())
        .containsEntry("kind", "TODO")
        .containsEntry("name", "Задачи");

    // The steps go into the returned Goal list right away.
    call(
        claude,
        "add_items",
        Map.of("listId", listId.toString(), "items", List.of(Map.of("name", "Первая неделя"))));
    assertThat(summaries(anna)).contains("Создал цель «80 силовых» (2027) и её список задач");
  }

  @Test
  void createGoalOfANameTheYearHasAnswersTheExistingOne() throws Exception {
    McpSyncClient claude = clients.assistantOf(anna);
    Map<String, Object> spanish =
        Map.of("year", 2027, "name", "Испанский", "progressKind", "by_tasks");

    String first = call(claude, "create_goal", spanish);
    String again =
        call(
            claude,
            "create_goal",
            Map.of("year", 2027, "name", " испанский ", "progressKind", "none"));
    String otherYear =
        call(
            claude,
            "create_goal",
            Map.of("year", 2026, "name", "Испанский", "progressKind", "none"));

    assertThat(JsonPath.<Boolean>read(again, "$.existing")).isTrue();
    assertThat(JsonPath.<String>read(again, "$.goal.id"))
        .isEqualTo(JsonPath.<String>read(first, "$.goal.id"));
    assertThat(JsonPath.<String>read(again, "$.goal.progressKind")).isEqualTo("by_tasks");
    assertThat(JsonPath.<Boolean>read(otherYear, "$.existing")).isFalse();
    assertThat(SyncRequests.changes(anna, "goal")).hasSize(2);
    assertThat(goalLists(anna)).hasSize(2);
    assertThat(summaries(anna)).hasSize(2);
  }

  @Test
  void createGoalFollowsTheAppsRules() throws Exception {
    McpSyncClient claude = clients.assistantOf(anna);
    UUID borisArea = UUID.randomUUID();
    UUID borisHabit = UUID.randomUUID();
    McpClients.switchGoals(boris, true);
    SyncRequests.pushApplied(
        boris,
        SyncRequests.upsert("life_area", borisArea, "{\"name\":\"Спорт\",\"position\":0.5}"),
        SyncRequests.upsert(
            "habit",
            borisHabit,
            "{\"name\":\"Зал\",\"period\":\"WEEK\",\"timesPerPeriod\":2,"
                + "\"createdOn\":\"2026-12-01\"}"));

    assertThat(
            code(
                claude,
                "create_goal",
                Map.of("year", 2028, "name", "Рано", "progressKind", "none")))
        .isEqualTo("goal.year_out_of_range");
    assertThat(
            code(
                claude,
                "create_goal",
                Map.of(
                    "year",
                    2027,
                    "name",
                    "Вес",
                    "progressKind",
                    "number",
                    "start",
                    80,
                    "target",
                    80)))
        .isEqualTo("goal.target_equals_start");
    assertThat(
            code(
                claude,
                "create_goal",
                Map.of("year", 2027, "name", "Зал", "progressKind", "from_habit", "target", 80)))
        .isEqualTo("goal.habit_required");
    assertThat(
            code(
                claude,
                "create_goal",
                Map.of(
                    "year",
                    2027,
                    "name",
                    "Зал",
                    "progressKind",
                    "from_habit",
                    "habitId",
                    borisHabit.toString(),
                    "target",
                    80)))
        .isEqualTo("goals.not_found");
    assertThat(
            code(
                claude,
                "create_goal",
                Map.of(
                    "year",
                    2027,
                    "name",
                    "Спорт",
                    "progressKind",
                    "none",
                    "lifeAreaId",
                    borisArea.toString())))
        .isEqualTo("goals.not_found");
    assertThat(
            code(
                claude,
                "create_goal",
                Map.of("year", 2027, "name", "Вес", "progressKind", "number", "target", 80)))
        .isEqualTo("validation.failed");
    assertThat(
            code(
                claude,
                "create_goal",
                Map.of("year", 2027, "name", "Шаги", "progressKind", "by_tasks", "target", 8)))
        .isEqualTo("validation.failed");

    assertThat(SyncRequests.changes(anna, "goal")).isEmpty();
    assertThat(goalLists(anna)).isEmpty();
    assertThat(summaries(anna)).isEmpty();
  }

  @Test
  void createGoalFromAHabitCountsItsCheckIns() throws Exception {
    McpSyncClient claude = clients.assistantOf(anna);
    String habit =
        call(claude, "create_habit", Map.of("name", "Зал", "period", "week", "timesPerPeriod", 2));
    String habitId = JsonPath.read(habit, "$.habit.id");

    String goal =
        call(
            claude,
            "create_goal",
            Map.of(
                "year",
                2027,
                "name",
                "80 силовых",
                "progressKind",
                "from_habit",
                "habitId",
                habitId,
                "target",
                80));

    assertThat(JsonPath.<String>read(goal, "$.goal.progress.habit.id")).isEqualTo(habitId);
    assertThat(JsonPath.<String>read(goal, "$.goal.progress.habit.name")).isEqualTo("Зал");
    assertThat(JsonPath.<Double>read(goal, "$.goal.progress.target")).isEqualTo(80.0);
  }

  @Test
  void updateGoalChangesOnlyTheFieldsGivenAndNullClears() throws Exception {
    McpSyncClient claude = clients.assistantOf(anna);
    UUID sport = UUID.randomUUID();
    SyncRequests.pushApplied(
        anna, SyncRequests.upsert("life_area", sport, "{\"name\":\"Спорт\",\"position\":0.5}"));
    UUID goalId =
        UUID.fromString(
            JsonPath.read(
                call(
                    claude,
                    "create_goal",
                    Map.of(
                        "year",
                        2027,
                        "name",
                        "Вес",
                        "why",
                        "Здоровье",
                        "lifeAreaId",
                        sport.toString(),
                        "progressKind",
                        "number",
                        "start",
                        90,
                        "target",
                        80,
                        "unit",
                        "кг")),
                "$.goal.id"));

    String renamed =
        call(
            claude,
            "update_goal",
            Map.of("goalId", goalId.toString(), "name", "Вес 78", "target", 78));
    assertThat(JsonPath.<String>read(renamed, "$.goal.name")).isEqualTo("Вес 78");
    assertThat(SyncRequests.fields(anna, "goal", goalId))
        .containsEntry("target", 78.0)
        .containsEntry("start", 90.0)
        .containsEntry("why", "Здоровье")
        .containsEntry("lifeAreaId", sport.toString())
        .containsEntry("unit", "кг");

    Map<String, Object> cleared = new HashMap<>();
    cleared.put("goalId", goalId.toString());
    cleared.put("why", null);
    cleared.put("unit", null);
    cleared.put("lifeAreaId", null);
    String answer = call(claude, "update_goal", cleared);
    assertThat(JsonPath.<Object>read(answer, "$.goal.lifeArea")).isNull();
    assertThat(SyncRequests.fields(anna, "goal", goalId))
        .containsEntry("why", null)
        .containsEntry("unit", null)
        .containsEntry("lifeAreaId", null)
        .containsEntry("name", "Вес 78");

    assertThat(code(claude, "update_goal", Map.of("goalId", goalId.toString(), "target", 90)))
        .isEqualTo("goal.target_equals_start");
    assertThat(summaries(anna))
        .containsExactlyInAnyOrder(
            "Изменил цель «Вес 78»",
            "Изменил цель «Вес 78»",
            "Создал цель «Вес» (2027) и её список задач");
  }

  @Test
  void updateGoalToAchievedSetsTheDayAndLeavingItClearsIt() throws Exception {
    McpSyncClient claude = clients.assistantOf(anna);
    String goalId =
        JsonPath.read(
            call(
                claude,
                "create_goal",
                Map.of("year", 2026, "name", "Марафон", "progressKind", "none")),
            "$.goal.id");

    String achieved = call(claude, "update_goal", Map.of("goalId", goalId, "status", "achieved"));
    assertThat(JsonPath.<String>read(achieved, "$.goal.status")).isEqualTo("achieved");
    assertThat(SyncRequests.fields(anna, "goal", UUID.fromString(goalId)))
        .containsEntry("status", "ACHIEVED")
        .containsEntry("achievedOn", "2026-12-20");

    clock.setToday(LocalDate.of(2026, 12, 21));
    call(claude, "update_goal", Map.of("goalId", goalId, "status", "ACHIEVED"));
    assertThat(SyncRequests.fields(anna, "goal", UUID.fromString(goalId)))
        .containsEntry("achievedOn", "2026-12-20");

    call(claude, "update_goal", Map.of("goalId", goalId, "status", "paused"));
    assertThat(SyncRequests.fields(anna, "goal", UUID.fromString(goalId)))
        .containsEntry("status", "PAUSED")
        .containsEntry("achievedOn", null);
    assertThat(summaries(anna)).contains("Отметил цель «Марафон» достигнутой");
  }

  @Test
  void updateGoalTakesNumbersOnlyOnANumberGoalAndNeverAnotherMembers() throws Exception {
    McpSyncClient claude = clients.assistantOf(anna);
    String goalId =
        JsonPath.read(
            call(
                claude,
                "create_goal",
                Map.of("year", 2027, "name", "Испанский", "progressKind", "by_tasks")),
            "$.goal.id");
    UUID borisArea = UUID.randomUUID();
    McpClients.switchGoals(boris, true);
    SyncRequests.pushApplied(
        boris,
        SyncRequests.upsert("life_area", borisArea, "{\"name\":\"Спорт\",\"position\":0.5}"));

    for (String number : List.of("start", "target", "unit")) {
      Object value = "unit".equals(number) ? "уроков" : 10;
      assertThat(code(claude, "update_goal", Map.of("goalId", goalId, number, value)))
          .isEqualTo("goal.not_number");
    }
    assertThat(
            code(
                claude,
                "update_goal",
                Map.of("goalId", goalId, "lifeAreaId", borisArea.toString())))
        .isEqualTo("goals.not_found");
    assertThat(
            code(
                clients.assistantOf(boris),
                "update_goal",
                Map.of("goalId", goalId, "name", "Чужая")))
        .isEqualTo("goals.not_found");
    assertThat(SyncRequests.fields(anna, "goal", UUID.fromString(goalId)))
        .containsEntry("name", "Испанский")
        .containsEntry("lifeAreaId", null);
    assertThat(summaries(anna)).hasSize(1);
    assertThat(summaries(boris)).isEmpty();
  }

  @Test
  void createHabitIsCreatedTodayNotStoppedAndOnceByName() throws Exception {
    McpSyncClient claude = clients.assistantOf(anna);

    String created =
        call(claude, "create_habit", Map.of("name", "Зал", "period", "week", "timesPerPeriod", 2));
    String again =
        call(claude, "create_habit", Map.of("name", " ЗАЛ", "period", "day", "timesPerPeriod", 1));

    UUID habitId = UUID.fromString(JsonPath.read(created, "$.habit.id"));
    assertThat(JsonPath.<Boolean>read(created, "$.existing")).isFalse();
    assertThat(JsonPath.<String>read(created, "$.habit.period")).isEqualTo("week");
    assertThat(JsonPath.<Boolean>read(again, "$.existing")).isTrue();
    assertThat(JsonPath.<String>read(again, "$.habit.id")).isEqualTo(habitId.toString());
    assertThat(SyncRequests.fields(anna, "habit", habitId))
        .containsEntry("name", "Зал")
        .containsEntry("period", "WEEK")
        .containsEntry("timesPerPeriod", 2)
        .containsEntry("stopped", false)
        .containsEntry("stoppedPeriods", List.of())
        .containsEntry("createdOn", "2026-12-20");
    assertThat(
            code(
                claude,
                "create_habit",
                Map.of("name", "Бег", "period", "week", "timesPerPeriod", 8)))
        .isEqualTo("habit.target_out_of_range");
    assertThat(SyncRequests.changes(anna, "habit")).hasSize(1);
    assertThat(summaries(anna)).containsExactly("Создал привычку «Зал», 2 раза в неделю");
  }

  @Test
  void updateHabitStopsAndResumesAsTheWebDoes() throws Exception {
    McpSyncClient claude = clients.assistantOf(anna);
    String habitId =
        JsonPath.read(
            call(
                claude,
                "create_habit",
                Map.of("name", "Anki", "period", "day", "timesPerPeriod", 1)),
            "$.habit.id");

    clock.setToday(LocalDate.of(2026, 12, 21));
    String stopped = call(claude, "update_habit", Map.of("habitId", habitId, "stopped", true));
    assertThat(JsonPath.<Boolean>read(stopped, "$.habit.stopped")).isTrue();
    assertThat(SyncRequests.fields(anna, "habit", UUID.fromString(habitId)))
        .containsEntry("stopped", true)
        .containsEntry("stoppedPeriods", List.of(stop("2026-12-21", null)));

    // Stopping again changes nothing.
    call(claude, "update_habit", Map.of("habitId", habitId, "stopped", true));
    clock.setToday(LocalDate.of(2026, 12, 23));
    call(claude, "update_habit", Map.of("habitId", habitId, "stopped", false, "name", "Anki 20"));
    assertThat(SyncRequests.fields(anna, "habit", UUID.fromString(habitId)))
        .containsEntry("stopped", false)
        .containsEntry("name", "Anki 20")
        .containsEntry("period", "DAY")
        .containsEntry("stoppedPeriods", List.of(stop("2026-12-21", "2026-12-23")));
    assertThat(summaries(anna))
        .containsExactly(
            "Возобновил привычку «Anki 20»",
            "Остановил привычку «Anki»",
            "Создал привычку «Anki», 1 раз в день");
  }

  @Test
  void updateHabitMovesItBetweenLifeAreasButNeverAnotherMembers() throws Exception {
    McpSyncClient claude = clients.assistantOf(anna);
    UUID sport = UUID.randomUUID();
    SyncRequests.pushApplied(
        anna, SyncRequests.upsert("life_area", sport, "{\"name\":\"Спорт\",\"position\":0.5}"));
    String habitId =
        JsonPath.read(
            call(
                claude,
                "create_habit",
                Map.of(
                    "name",
                    "Зал",
                    "period",
                    "week",
                    "timesPerPeriod",
                    2,
                    "lifeAreaId",
                    sport.toString())),
            "$.habit.id");
    assertThat(
            JsonPath.<String>read(
                call(claude, "update_habit", Map.of("habitId", habitId)), "$.habit.lifeArea.name"))
        .isEqualTo("Спорт");

    Map<String, Object> none = new HashMap<>();
    none.put("habitId", habitId);
    none.put("lifeAreaId", null);
    assertThat(JsonPath.<Object>read(call(claude, "update_habit", none), "$.habit.lifeArea"))
        .isNull();
    McpClients.switchGoals(boris, true);
    assertThat(
            code(
                clients.assistantOf(boris),
                "update_habit",
                Map.of("habitId", habitId, "stopped", true)))
        .isEqualTo("goals.not_found");
    assertThat(SyncRequests.fields(anna, "habit", UUID.fromString(habitId)))
        .containsEntry("lifeAreaId", null)
        .containsEntry("stopped", false);
    assertThat(summaries(anna))
        .containsExactlyInAnyOrder(
            "Изменил привычку «Зал»", "Создал привычку «Зал», 2 раза в неделю");
  }

  @Test
  void everyPlanningToolIsGoalsDisabledWhileTheSwitchIsOff() throws Exception {
    McpSyncClient claude = clients.assistantOf(anna);
    String goalId =
        JsonPath.read(
            call(
                claude,
                "create_goal",
                Map.of("year", 2027, "name", "Испанский", "progressKind", "none")),
            "$.goal.id");
    String habitId =
        JsonPath.read(
            call(
                claude,
                "create_habit",
                Map.of("name", "Anki", "period", "day", "timesPerPeriod", 1)),
            "$.habit.id");
    McpClients.switchGoals(anna, false);

    assertThat(
            code(
                claude, "create_goal", Map.of("year", 2027, "name", "Бег", "progressKind", "none")))
        .isEqualTo("goals.disabled");
    assertThat(code(claude, "update_goal", Map.of("goalId", goalId, "name", "Бег")))
        .isEqualTo("goals.disabled");
    assertThat(
            code(
                claude,
                "create_habit",
                Map.of("name", "Бег", "period", "day", "timesPerPeriod", 1)))
        .isEqualTo("goals.disabled");
    assertThat(code(claude, "update_habit", Map.of("habitId", habitId, "stopped", true)))
        .isEqualTo("goals.disabled");
    assertThat(summaries(anna)).hasSize(2);

    // The switch is answered before the arguments: an Assistant learns to turn it on first.
    assertThat(
            code(
                claude,
                "create_goal",
                Map.of("year", 2027, "name", "Бег", "progressKind", "none", "unit", "км")))
        .isEqualTo("goals.disabled");
    assertThat(code(claude, "create_habit", Map.of("name", "Бег"))).isEqualTo("goals.disabled");
    assertThat(code(claude, "update_goal", Map.of("goalId", "not-an-id")))
        .isEqualTo("goals.disabled");
  }

  /** A stopped period as the web writes it. */
  private static Map<String, Object> stop(String from, String to) {
    Map<String, Object> period = new HashMap<>();
    period.put("from", from);
    period.put("to", to);
    return period;
  }

  /** The fields of the row a pull since {@code version} returns. */
  @SuppressWarnings("unchecked") // JsonPath returns the JSON object as a Map.
  private static Map<String, Object> pulled(Browser device, long version, String table, UUID id)
      throws Exception {
    Map<String, Object> change = SyncRequests.change(device, version, table, id);
    assertThat(change).as("%s %s pulled", table, id).isNotNull();
    return (Map<String, Object>) change.get("fields");
  }

  /** The Goal lists a first pull gives the Member. */
  @SuppressWarnings("unchecked") // JsonPath returns the JSON object as a Map.
  private static List<Map<String, Object>> goalLists(Browser member) throws Exception {
    return SyncRequests.changes(member, "list").stream()
        .filter(list -> ((Map<String, Object>) list.get("fields")).get("goalId") != null)
        .toList();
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

  /** The error code of the tool's call, which must be an error. */
  private static String code(McpSyncClient client, String tool, Map<String, Object> arguments) {
    return JsonPath.read(error(client, tool, arguments), "$.code");
  }
}
