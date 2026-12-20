package io.github.aborgatin.familyapp.mcp;

import static io.github.aborgatin.familyapp.ListOperations.add;
import static io.github.aborgatin.familyapp.ListOperations.done;
import static io.github.aborgatin.familyapp.mcp.McpClients.call;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import io.github.aborgatin.familyapp.Browser;
import io.github.aborgatin.familyapp.FreshInstallation;
import io.github.aborgatin.familyapp.PostgresTestcontainer;
import io.github.aborgatin.familyapp.SyncRequests;
import io.github.aborgatin.familyapp.TestClock;
import io.modelcontextprotocol.client.McpSyncClient;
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
 * The Goals read tools (spec #167 "Tools" Read; ticket #176) called through the MCP Java SDK's
 * client: {@code get_goals_overview} and {@code get_month_review}, only for the Member the
 * Assistant acts as and only while their Goals switch is on. Today is Sunday 2026-12-20.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureMockMvc
@Import({PostgresTestcontainer.class, TestClock.Config.class})
class McpGoalsToolsTest {

  static final String DISABLED_MESSAGE =
      "«Цели и сферы» выключены. Их можно включить в Настройках приложения.";

  @Autowired MockMvc mvc;
  @Autowired JdbcTemplate jdbc;
  @Autowired TestClock clock;
  @LocalServerPort int port;

  Browser anna;
  Browser boris;
  final List<McpSyncClient> clients = new ArrayList<>();

  final UUID sport = UUID.randomUUID();
  final UUID money = UUID.randomUUID();
  final UUID jogging = UUID.randomUUID();
  final UUID marathon = UUID.randomUUID();
  final UUID runDays = UUID.randomUUID();
  final UUID garage = UUID.randomUUID();
  final UUID garageList = UUID.randomUUID();
  final UUID piano = UUID.randomUUID();
  final UUID nextYear = UUID.randomUUID();
  final UUID achieved = UUID.randomUUID();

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
  void bothToolsAreGoalsDisabledWhileTheSwitchIsOff() throws Exception {
    McpSyncClient claude = assistantOf(anna);

    for (String tool : List.of("get_goals_overview", "get_month_review")) {
      String error = McpClients.error(claude, tool, Map.of());
      assertThat(JsonPath.<String>read(error, "$.code")).isEqualTo("goals.disabled");
      assertThat(JsonPath.<Map<String, Object>>read(error, "$.params")).isEmpty();
      assertThat(JsonPath.<String>read(error, "$.message")).isEqualTo(DISABLED_MESSAGE);
    }

    switchGoals(anna, true);
    call(claude, "get_goals_overview", Map.of());
    switchGoals(anna, false);

    assertThat(
            JsonPath.<String>read(McpClients.error(claude, "get_month_review", Map.of()), "$.code"))
        .isEqualTo("goals.disabled");
  }

  @Test
  void getGoalsOverviewGivesLifeAreasGoalsWithProgressAndHabitsWithStreaks() throws Exception {
    annasGoals();

    String overview = call(assistantOf(anna), "get_goals_overview", Map.of());

    assertThat(JsonPath.<Integer>read(overview, "$.year")).isEqualTo(2026);
    assertThat(JsonPath.<String>read(overview, "$.today")).isEqualTo("2026-12-20");
    assertThat(JsonPath.<Double>read(overview, "$.yearMarker")).isCloseTo(97.0, within(0.01));
    assertThat(JsonPath.<List<String>>read(overview, "$.lifeAreas[*].name"))
        .containsExactly(
            "Спорт",
            "Деньги",
            "Здоровье и спорт",
            "Семья и дети",
            "Отношения",
            "Работа",
            "Деньги",
            "Развитие",
            "Друзья",
            "Отдых и хобби",
            "Дом");
    assertThat(JsonPath.<Map<String, Object>>read(overview, "$.lifeAreas[0]"))
        .containsEntry("id", sport.toString())
        .containsEntry("anchor", "8 — бегаю 3 раза в неделю");
    assertThat(JsonPath.<Object>read(overview, "$.lifeAreas[1].anchor")).isNull();

    // Спорт first (active, then paused), «Без сферы» last; next year's Goal is not this year's.
    assertThat(JsonPath.<List<String>>read(overview, "$.goals[*].name"))
        .containsExactly("Марафон", "100 пробежек", "Пианино", "Гараж", "Ремонт");
    Map<String, Object> run = JsonPath.read(overview, "$.goals[0]");
    assertThat(run)
        .containsEntry("id", marathon.toString())
        .containsEntry("why", "Для себя")
        .containsEntry("lifeArea", Map.of("id", sport.toString(), "name", "Спорт"))
        .containsEntry("status", "active")
        .containsEntry("progressKind", "number")
        .containsEntry("url", "https://localhost/goals/" + marathon);
    assertThat(JsonPath.<Map<String, Object>>read(overview, "$.goals[0].progress"))
        .containsEntry("start", 0.0)
        .containsEntry("value", 34.0)
        .containsEntry("target", 80.0)
        .containsEntry("unit", "км")
        .containsEntry("percent", 42.5)
        .containsEntry("pace", "behind");

    Map<String, Object> fromHabit = JsonPath.read(overview, "$.goals[1].progress");
    assertThat(fromHabit)
        .containsEntry("value", 5.0)
        .containsEntry("target", 4.0)
        .containsEntry("percent", 100.0)
        .containsEntry("pace", "ahead")
        .containsEntry("habit", Map.of("id", jogging.toString(), "name", "Бег"));
    assertThat(JsonPath.<String>read(overview, "$.goals[1].progressKind")).isEqualTo("from_habit");

    assertThat(JsonPath.<String>read(overview, "$.goals[2].status")).isEqualTo("paused");
    assertThat(JsonPath.<Object>read(overview, "$.goals[2].progress")).isNull();

    assertThat(JsonPath.<Object>read(overview, "$.goals[3].lifeArea")).isNull();
    assertThat(JsonPath.<Map<String, Object>>read(overview, "$.goals[3].progress"))
        .containsEntry("value", 1.0)
        .containsEntry("target", 3.0)
        .containsEntry("percent", 33.3)
        .containsEntry("pace", "behind");
    assertThat(JsonPath.<List<String>>read(overview, "$.goals[3].openSteps[*].name"))
        .containsExactly("Полки", "Свет");
    assertThat(JsonPath.<Map<String, Object>>read(overview, "$.goals[3].openSteps[0]"))
        .containsEntry("dueDate", "2026-12-27")
        .containsKey("id")
        .containsEntry(
            "url",
            "https://localhost/lists/%s/items/%s"
                .formatted(garageList, JsonPath.read(overview, "$.goals[3].openSteps[0].id")));
    assertThat(JsonPath.<String>read(overview, "$.goals[4].status")).isEqualTo("achieved");

    assertThat(JsonPath.<List<Map<String, Object>>>read(overview, "$.habits"))
        .singleElement()
        .satisfies(
            habit ->
                assertThat(habit)
                    .containsEntry("id", jogging.toString())
                    .containsEntry("name", "Бег")
                    .containsEntry("lifeArea", Map.of("id", sport.toString(), "name", "Спорт"))
                    .containsEntry("period", "week")
                    .containsEntry("timesPerPeriod", 2)
                    .containsEntry("thisPeriod", 1)
                    .containsEntry("streak", 2)
                    .containsEntry("stopped", false));

    String next = call(assistantOf(anna), "get_goals_overview", Map.of("year", 2027));
    assertThat(JsonPath.<List<String>>read(next, "$.goals[*].name")).containsExactly("Новый год");
    assertThat(JsonPath.<Double>read(next, "$.yearMarker")).isEqualTo(0.0);
    assertThat(JsonPath.<Map<String, Object>>read(next, "$.goals[0].progress"))
        .containsEntry("percent", 0.0)
        .containsEntry("pace", "ahead");
  }

  @Test
  void anotherMembersGoalsAreNeverRead() throws Exception {
    annasGoals();
    switchGoals(boris, true);
    McpSyncClient borisClaude = assistantOf(boris);

    String overview = call(borisClaude, "get_goals_overview", Map.of());
    assertThat(JsonPath.<List<Object>>read(overview, "$.goals")).isEmpty();
    assertThat(JsonPath.<List<Object>>read(overview, "$.habits")).isEmpty();
    assertThat(JsonPath.<List<String>>read(overview, "$.lifeAreas[*].name"))
        .doesNotContain("Спорт")
        .hasSize(9);

    String review = call(borisClaude, "get_month_review", Map.of());
    assertThat(JsonPath.<List<Object>>read(review, "$.ratings")).isEmpty();
    assertThat(JsonPath.<List<Object>>read(review, "$.habits")).isEmpty();
    assertThat(JsonPath.<List<Object>>read(review, "$.achieved")).isEmpty();
    assertThat(JsonPath.<Integer>read(review, "$.stepsDone")).isZero();
    assertThat(JsonPath.<Object>read(review, "$.answers.worked")).isNull();
  }

  @Test
  void getMonthReviewGivesRatingsWithLastMonthsValueWhatChangedAndTheAnswers() throws Exception {
    annasGoals();
    SyncRequests.pushApplied(
        anna,
        rating(sport, "2026-11", 6),
        rating(sport, "2026-12", 8),
        rating(money, "2026-12", 5),
        SyncRequests.upsert(
            "monthly_review",
            UUID.randomUUID(),
            "{\"month\":\"2026-12\",\"worked\":\"Бегала\",\"focus\":\"Сон\"}"));
    McpSyncClient claude = assistantOf(anna);

    String december = call(claude, "get_month_review", Map.of());

    assertThat(JsonPath.<String>read(december, "$.month")).isEqualTo("2026-12");
    assertThat(JsonPath.<String>read(december, "$.url"))
        .isEqualTo("https://localhost/goals/reviews/2026-12");
    assertThat(JsonPath.<List<Map<String, Object>>>read(december, "$.ratings"))
        .containsExactly(
            ratingOf(sport, "Спорт", 8, 6, 2), ratingOf(money, "Деньги", 5, null, null));
    assertThat(JsonPath.<List<Map<String, Object>>>read(december, "$.habits"))
        .containsExactly(Map.of("id", jogging.toString(), "name", "Бег", "checkIns", 5));
    assertThat(JsonPath.<List<Map<String, Object>>>read(december, "$.achieved"))
        .containsExactly(
            Map.of(
                "id",
                achieved.toString(),
                "name",
                "Ремонт",
                "achievedOn",
                "2026-12-05",
                "url",
                "https://localhost/goals/" + achieved));
    assertThat(JsonPath.<Integer>read(december, "$.stepsDone")).isEqualTo(1);
    assertThat(JsonPath.<Map<String, Object>>read(december, "$.answers"))
        .containsEntry("worked", "Бегала")
        .containsEntry("didnt", null)
        .containsEntry("focus", "Сон");

    String november = call(claude, "get_month_review", Map.of("month", "2026-11"));
    assertThat(JsonPath.<List<Map<String, Object>>>read(november, "$.ratings"))
        .containsExactly(ratingOf(sport, "Спорт", 6, null, null));
    assertThat(JsonPath.<List<Map<String, Object>>>read(november, "$.habits"))
        .containsExactly(Map.of("id", jogging.toString(), "name", "Бег", "checkIns", 0));
    assertThat(JsonPath.<List<Object>>read(november, "$.achieved")).isEmpty();
    assertThat(JsonPath.<Integer>read(november, "$.stepsDone")).isZero();
    assertThat(JsonPath.<Object>read(november, "$.answers.focus")).isNull();
  }

  @Test
  void theDefaultMonthIsTheOneTheReviewScreenOpensOn() throws Exception {
    switchGoals(anna, true);
    switchGoals(boris, true);
    SyncRequests.pushApplied(
        anna,
        SyncRequests.upsert("life_area", sport, "{\"name\":\"Спорт\",\"position\":0.5}"),
        rating(sport, "2026-12", 8));
    McpSyncClient annaClaude = assistantOf(anna);
    McpSyncClient borisClaude = assistantOf(boris);

    clock.setToday(LocalDate.of(2027, 1, 7));
    // Anna rated December: January; Boris did not: December, until the 7th.
    assertThat(JsonPath.<String>read(call(annaClaude, "get_month_review", Map.of()), "$.month"))
        .isEqualTo("2027-01");
    assertThat(JsonPath.<String>read(call(borisClaude, "get_month_review", Map.of()), "$.month"))
        .isEqualTo("2026-12");

    clock.setToday(LocalDate.of(2027, 1, 8));
    assertThat(JsonPath.<String>read(call(borisClaude, "get_month_review", Map.of()), "$.month"))
        .isEqualTo("2027-01");
  }

  @Test
  void aWrongMonthOrYearIsValidationFailed() throws Exception {
    switchGoals(anna, true);
    McpSyncClient claude = assistantOf(anna);

    String month = McpClients.error(claude, "get_month_review", Map.of("month", "2026-13"));
    assertThat(JsonPath.<String>read(month, "$.code")).isEqualTo("validation.failed");
    assertThat(JsonPath.<List<String>>read(month, "$.params.errors[*].field"))
        .containsExactly("month");
    String year = McpClients.error(claude, "get_goals_overview", Map.of("year", "2026"));
    assertThat(JsonPath.<List<String>>read(year, "$.params.errors[*].field"))
        .containsExactly("year");
  }

  /**
   * Anna's Goals switch on, her Life areas «Спорт» and «Деньги» before the starter set, the Habit
   * «Бег» with its Check-ins, and Goals of every Progress kind.
   */
  private void annasGoals() throws Exception {
    switchGoals(anna, true);
    SyncRequests.pushApplied(
        anna,
        SyncRequests.upsert(
            "life_area",
            sport,
            "{\"name\":\"Спорт\",\"anchor\":\"8 — бегаю 3 раза в неделю\",\"position\":0.5}"),
        SyncRequests.upsert("life_area", money, "{\"name\":\"Деньги\",\"position\":0.7}"),
        SyncRequests.upsert(
            "habit",
            jogging,
            ("{\"name\":\"Бег\",\"period\":\"WEEK\",\"timesPerPeriod\":2,"
                    + "\"createdOn\":\"2026-11-30\",\"lifeAreaId\":\"%s\"}")
                .formatted(sport)),
        // Nov 30 – Dec 6 and Dec 7 – 13 done twice; this week (Dec 14 – 20) once so far.
        checkIn("2026-12-01"),
        checkIn("2026-12-03"),
        checkIn("2026-12-08"),
        checkIn("2026-12-09"),
        checkIn("2026-12-15"));
    later();
    SyncRequests.pushApplied(
        anna,
        goal(garage, "Гараж", "\"progressKind\":\"BY_TASKS\""),
        SyncRequests.upsert(
            "list",
            garageList,
            "{\"name\":\"Задачи\",\"kind\":\"TODO\",\"visibility\":\"PRIVATE\",\"goalId\":\"%s\"}"
                .formatted(garage)));
    UUID doneStep = UUID.randomUUID();
    SyncRequests.pushApplied(
        anna,
        add(doneStep, garageList, "Стеллаж"),
        done(doneStep, true),
        SyncRequests.upsert(
            "item",
            UUID.randomUUID(),
            "{\"listId\":\"%s\",\"text\":\"Полки\",\"dueDate\":\"2026-12-27\"}"
                .formatted(garageList)));
    later();
    SyncRequests.pushApplied(anna, add(UUID.randomUUID(), garageList, "Свет"));
    SyncRequests.pushApplied(
        anna,
        goal(
            piano,
            "Пианино",
            "\"progressKind\":\"NONE\",\"lifeAreaId\":\"%s\",\"status\":\"PAUSED\""
                .formatted(sport)));
    later();
    SyncRequests.pushApplied(
        anna,
        goal(
            marathon,
            "Марафон",
            ("\"progressKind\":\"NUMBER\",\"lifeAreaId\":\"%s\",\"why\":\"Для себя\","
                    + "\"start\":0,\"target\":80,\"current\":34,\"unit\":\"км\"")
                .formatted(sport)));
    later();
    SyncRequests.pushApplied(
        anna,
        goal(
            runDays,
            "100 пробежек",
            "\"progressKind\":\"FROM_HABIT\",\"lifeAreaId\":\"%s\",\"habitId\":\"%s\",\"target\":4"
                .formatted(sport, jogging)),
        goal(
            achieved,
            "Ремонт",
            "\"progressKind\":\"NONE\",\"status\":\"ACHIEVED\",\"achievedOn\":\"2026-12-05\""),
        SyncRequests.upsert(
            "goal",
            nextYear,
            ("{\"year\":2027,\"name\":\"Новый год\",\"status\":\"ACTIVE\","
                + "\"progressKind\":\"NUMBER\",\"start\":10,\"target\":20,\"current\":10}")));
  }

  /** Moves the clock a minute on, so rows written next are created later. */
  private void later() {
    clock.set(clock.instant().plusSeconds(60));
  }

  /** A Goal of 2026, ACTIVE unless the fields say otherwise. */
  private static String goal(UUID id, String name, String fields) {
    String status = fields.contains("\"status\"") ? "" : "\"status\":\"ACTIVE\",";
    return SyncRequests.upsert(
        "goal", id, "{\"year\":2026,\"name\":\"%s\",%s%s}".formatted(name, status, fields));
  }

  private String checkIn(String day) {
    return SyncRequests.upsert(
        "check_in",
        UUID.randomUUID(),
        "{\"habitId\":\"%s\",\"day\":\"%s\"}".formatted(jogging, day));
  }

  private static String rating(UUID lifeArea, String month, int value) {
    return SyncRequests.upsert(
        "area_rating",
        UUID.randomUUID(),
        "{\"lifeAreaId\":\"%s\",\"month\":\"%s\",\"value\":%d}".formatted(lifeArea, month, value));
  }

  private static Map<String, Object> ratingOf(
      UUID lifeArea, String name, int value, Integer previous, Integer change) {
    Map<String, Object> rating = new HashMap<>();
    rating.put("lifeArea", Map.of("id", lifeArea.toString(), "name", name));
    rating.put("value", value);
    rating.put("previous", previous);
    rating.put("change", change);
    return rating;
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
