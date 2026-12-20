package io.github.aborgatin.familyapp.goals;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;

import io.github.aborgatin.familyapp.Browser;
import io.github.aborgatin.familyapp.FreshInstallation;
import io.github.aborgatin.familyapp.PostgresTestcontainer;
import io.github.aborgatin.familyapp.SyncRequests;
import io.github.aborgatin.familyapp.TestClock;
import java.time.LocalDate;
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
 * Goals (spec #151 "Yearly Goals", ticket #157): the {@code goal} table of the push and pull, a
 * Goal of this or next year measured by a Number (start, target, current, either direction) or by
 * nothing (None), with its Goal status; deleting its Life area moves it to «Без сферы».
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import({PostgresTestcontainer.class, TestClock.Config.class})
class GoalsSyncTest {

  static final String GOAL = "goal";

  @Autowired MockMvc mvc;
  @Autowired JdbcTemplate jdbc;
  @Autowired TestClock clock;

  Browser anna;
  UUID sport;

  @BeforeEach
  void annaWithALifeArea() throws Exception {
    FreshInstallation.reset(jdbc);
    clock.setToday(LocalDate.of(2026, 12, 10));
    anna = SyncRequests.bootstrapAnna(mvc);
    sport = UUID.randomUUID();
    SyncRequests.pushApplied(
        anna, SyncRequests.upsert("life_area", sport, "{\"name\":\"Спорт\",\"position\":1}"));
  }

  @Test
  void aNumberGoalHasAYearANameAWhyALifeAreaAStatusAndItsNumbers() throws Exception {
    UUID id = UUID.randomUUID();

    SyncRequests.pushApplied(
        anna,
        SyncRequests.upsert(
            GOAL,
            id,
            """
            {"year":2027,"name":"Полумарафон","why":"Чтобы бегать с сыном","lifeAreaId":"%s",
             "status":"ACTIVE","progressKind":"NUMBER","start":0,"target":21.1,"current":3.5,
             "unit":"км"}
            """
                .formatted(sport)));

    assertThat(SyncRequests.fields(anna, GOAL, id))
        .containsEntry("memberId", SyncRequests.memberId(anna))
        .containsEntry("year", 2027)
        .containsEntry("name", "Полумарафон")
        .containsEntry("why", "Чтобы бегать с сыном")
        .containsEntry("lifeAreaId", sport.toString())
        .containsEntry("status", "ACTIVE")
        .containsEntry("achievedOn", null)
        .containsEntry("progressKind", "NUMBER")
        .containsEntry("start", 0.0)
        .containsEntry("target", 21.1)
        .containsEntry("current", 3.5)
        .containsEntry("unit", "км")
        .containsKey("createdAt");
  }

  @Test
  void aNoneGoalHasNoNumbersAndNoLifeArea() throws Exception {
    UUID id = UUID.randomUUID();

    SyncRequests.pushApplied(anna, SyncRequests.upsert(GOAL, id, noneGoal(2026, "Читать")));

    assertThat(SyncRequests.fields(anna, GOAL, id))
        .containsEntry("progressKind", "NONE")
        .containsEntry("lifeAreaId", null)
        .containsEntry("why", null)
        .containsEntry("start", null)
        .containsEntry("target", null)
        .containsEntry("current", null)
        .containsEntry("unit", null);
  }

  @Test
  void aNewNumberGoalsCurrentValueStartsAtItsStart() throws Exception {
    UUID id = UUID.randomUUID();

    SyncRequests.pushApplied(
        anna,
        SyncRequests.upsert(
            GOAL,
            id,
            """
            {"year":2027,"name":"Бег","status":"ACTIVE","progressKind":"NUMBER","start":5,
             "target":80}
            """));

    assertThat(SyncRequests.fields(anna, GOAL, id))
        .containsEntry("start", 5.0)
        .containsEntry("current", 5.0)
        .containsEntry("unit", null);
  }

  @Test
  void aNumberGoalMayCountDown() throws Exception {
    UUID id = UUID.randomUUID();

    SyncRequests.pushApplied(anna, SyncRequests.upsert(GOAL, id, numberGoal(2027, 90, 80)));

    assertThat(SyncRequests.fields(anna, GOAL, id))
        .containsEntry("start", 90.0)
        .containsEntry("target", 80.0);
  }

  @Test
  void aNumberGoalsTargetDiffersFromItsStart() throws Exception {
    UUID id = UUID.randomUUID();
    SyncRequests.pushApplied(anna, SyncRequests.upsert(GOAL, id, numberGoal(2027, 90, 80)));

    SyncRequests.push(
            anna,
            SyncRequests.upsert(GOAL, UUID.randomUUID(), numberGoal(2027, 80, 80)),
            SyncRequests.upsert(GOAL, id, "{\"target\":90}"),
            SyncRequests.upsert(GOAL, id, "{\"start\":80.0}"))
        .andExpect(jsonPath("$.results[*].status", contains("rejected", "rejected", "rejected")))
        .andExpect(
            jsonPath(
                "$.results[*].code",
                contains(
                    "goal.target_equals_start",
                    "goal.target_equals_start",
                    "goal.target_equals_start")));

    assertThat(SyncRequests.fields(anna, GOAL, id)).containsEntry("target", 80.0);
  }

  @Test
  void aNewNumberGoalNeedsItsYearNameStatusKindStartAndTarget() throws Exception {
    SyncRequests.push(
            anna,
            SyncRequests.upsert(GOAL, UUID.randomUUID(), "{\"progressKind\":\"NUMBER\"}"),
            SyncRequests.upsert(GOAL, UUID.randomUUID(), "{}"))
        .andExpect(
            jsonPath("$.results[0].params.errors[*].field")
                .value(containsInAnyOrder("year", "name", "status", "start", "target")))
        .andExpect(
            jsonPath("$.results[1].params.errors[*].field")
                .value(containsInAnyOrder("year", "name", "status", "progressKind")));
  }

  @Test
  void aByTasksGoalHasNoNumbers() throws Exception {
    UUID id = UUID.randomUUID();

    SyncRequests.pushApplied(
        anna,
        SyncRequests.upsert(
            GOAL,
            id,
            "{\"year\":2027,\"name\":\"Ремонт\",\"status\":\"ACTIVE\","
                + "\"progressKind\":\"BY_TASKS\",\"start\":0,\"target\":5}"));

    assertThat(SyncRequests.fields(anna, GOAL, id))
        .containsEntry("progressKind", "BY_TASKS")
        .containsEntry("start", null)
        .containsEntry("target", null)
        .containsEntry("current", null);
  }

  @Test
  void aFromHabitGoalCountsOneOfItsMembersHabitsTowardsATarget() throws Exception {
    UUID jogging = habit();
    UUID id = UUID.randomUUID();

    SyncRequests.pushApplied(
        anna, SyncRequests.upsert(GOAL, id, fromHabitGoal(2027, jogging, 100)));

    assertThat(SyncRequests.fields(anna, GOAL, id))
        .containsEntry("progressKind", "FROM_HABIT")
        .containsEntry("habitId", jogging.toString())
        .containsEntry("target", 100.0)
        .containsEntry("start", null)
        .containsEntry("current", null)
        .containsEntry("unit", null);
  }

  @Test
  void aFromHabitGoalNeedsALiveHabit() throws Exception {
    UUID deleted = habit();
    SyncRequests.pushApplied(anna, SyncRequests.delete("habit", deleted));
    UUID unknown = UUID.randomUUID();

    SyncRequests.push(
            anna,
            SyncRequests.upsert(
                GOAL,
                UUID.randomUUID(),
                "{\"year\":2027,\"name\":\"Бег\",\"status\":\"ACTIVE\","
                    + "\"progressKind\":\"FROM_HABIT\",\"target\":100}"),
            SyncRequests.upsert(GOAL, UUID.randomUUID(), fromHabitGoal(2027, deleted, 100)),
            SyncRequests.upsert(GOAL, UUID.randomUUID(), fromHabitGoal(2027, unknown, 100)))
        .andExpect(
            jsonPath(
                "$.results[*].code",
                contains("goal.habit_required", "goal.habit_required", "goals.not_found")))
        .andExpect(jsonPath("$.results[2].params.habitId").value(unknown.toString()));
  }

  @Test
  void aFromHabitGoalMovesOnlyToAnotherLiveHabitOfItsMembers() throws Exception {
    UUID jogging = habit();
    UUID reading = habit();
    UUID deleted = habit();
    SyncRequests.pushApplied(anna, SyncRequests.delete("habit", deleted));
    UUID id = UUID.randomUUID();
    SyncRequests.pushApplied(
        anna, SyncRequests.upsert(GOAL, id, fromHabitGoal(2027, jogging, 100)));

    SyncRequests.push(
            anna,
            SyncRequests.upsert(GOAL, id, "{\"habitId\":\"%s\"}".formatted(deleted)),
            SyncRequests.upsert(GOAL, id, "{\"habitId\":null}"))
        .andExpect(
            jsonPath("$.results[*].code", contains("goal.habit_required", "goal.habit_required")));
    SyncRequests.pushApplied(
        anna, SyncRequests.upsert(GOAL, id, "{\"habitId\":\"%s\"}".formatted(reading)));

    assertThat(SyncRequests.fields(anna, GOAL, id)).containsEntry("habitId", reading.toString());
  }

  @Test
  void aFromHabitGoalsTargetIsAWholeNumberOfCheckInsFromOne() throws Exception {
    UUID jogging = habit();
    UUID id = UUID.randomUUID();
    SyncRequests.pushApplied(
        anna, SyncRequests.upsert(GOAL, id, fromHabitGoal(2027, jogging, 100)));

    SyncRequests.push(
            anna,
            SyncRequests.upsert(GOAL, UUID.randomUUID(), fromHabitGoal(2027, jogging, 0)),
            SyncRequests.upsert(GOAL, id, "{\"target\":2.5}"),
            SyncRequests.upsert(GOAL, id, "{\"target\":null}"))
        .andExpect(jsonPath("$.results[*].status", contains("rejected", "rejected", "rejected")))
        .andExpect(
            jsonPath("$.results[*].params.errors[0].code")
                .value(contains("value.invalid", "value.invalid", "required")));
    SyncRequests.pushApplied(anna, SyncRequests.upsert(GOAL, id, "{\"target\":120}"));

    assertThat(SyncRequests.fields(anna, GOAL, id))
        .containsEntry("target", 120.0)
        .containsEntry("habitId", jogging.toString());
  }

  @Test
  void aNewGoalIsForThisYearOrNext() throws Exception {
    SyncRequests.push(
            anna,
            SyncRequests.upsert(GOAL, UUID.randomUUID(), noneGoal(2025, "Раньше")),
            SyncRequests.upsert(GOAL, UUID.randomUUID(), noneGoal(2026, "Этот")),
            SyncRequests.upsert(GOAL, UUID.randomUUID(), noneGoal(2027, "Следующий")),
            SyncRequests.upsert(GOAL, UUID.randomUUID(), noneGoal(2028, "Позже")))
        .andExpect(
            jsonPath("$.results[*].status", contains("rejected", "applied", "applied", "rejected")))
        .andExpect(jsonPath("$.results[0].code").value("goal.year_out_of_range"))
        .andExpect(jsonPath("$.results[3].code").value("goal.year_out_of_range"));
  }

  @Test
  void onNewYearsDayLastYearIsStillAllowedForADayBehind() throws Exception {
    clock.setToday(LocalDate.of(2027, 1, 1));
    SyncRequests.pushApplied(
        anna, SyncRequests.upsert(GOAL, UUID.randomUUID(), noneGoal(2026, "А")));

    clock.setToday(LocalDate.of(2027, 1, 2));
    SyncRequests.push(anna, SyncRequests.upsert(GOAL, UUID.randomUUID(), noneGoal(2026, "Б")))
        .andExpect(jsonPath("$.results[0].code").value("goal.year_out_of_range"));
  }

  @Test
  void nextYearTakesNoNewGoalBeforeNovember() throws Exception {
    clock.setToday(LocalDate.of(2026, 6, 10));
    UUID id = UUID.randomUUID();
    SyncRequests.pushApplied(anna, SyncRequests.upsert(GOAL, id, noneGoal(2026, "Этот")));

    SyncRequests.push(
            anna,
            SyncRequests.upsert(GOAL, UUID.randomUUID(), noneGoal(2027, "Следующий")),
            SyncRequests.upsert(GOAL, id, "{\"year\":2027}"))
        .andExpect(jsonPath("$.results[*].status", contains("rejected", "rejected")))
        .andExpect(
            jsonPath(
                "$.results[*].code", contains("goal.year_out_of_range", "goal.year_out_of_range")));
  }

  @Test
  void nextYearOpensOnTheFirstOfNovemberWithADaysLeeway() throws Exception {
    clock.setToday(LocalDate.of(2026, 10, 30));
    SyncRequests.push(anna, SyncRequests.upsert(GOAL, UUID.randomUUID(), noneGoal(2027, "А")))
        .andExpect(jsonPath("$.results[0].code").value("goal.year_out_of_range"));

    clock.setToday(LocalDate.of(2026, 10, 31));
    SyncRequests.pushApplied(
        anna, SyncRequests.upsert(GOAL, UUID.randomUUID(), noneGoal(2027, "Б")));

    clock.setToday(LocalDate.of(2026, 11, 1));
    SyncRequests.pushApplied(
        anna, SyncRequests.upsert(GOAL, UUID.randomUUID(), noneGoal(2027, "В")));
  }

  @Test
  void onNewYearsEveTheYearAfterNextIsStillClosed() throws Exception {
    // A day ahead it is January 1st, and the year after it opens only in November.
    clock.setToday(LocalDate.of(2026, 12, 31));
    SyncRequests.push(anna, SyncRequests.upsert(GOAL, UUID.randomUUID(), noneGoal(2028, "А")))
        .andExpect(jsonPath("$.results[0].code").value("goal.year_out_of_range"));
  }

  @Test
  void aPastYearsGoalStaysEditable() throws Exception {
    UUID id = UUID.randomUUID();
    SyncRequests.pushApplied(anna, SyncRequests.upsert(GOAL, id, numberGoal(2026, 90, 80)));
    clock.setToday(LocalDate.of(2028, 3, 1));

    SyncRequests.pushApplied(
        anna,
        SyncRequests.upsert(
            GOAL, id, "{\"name\":\"Вес 80\",\"current\":85.5,\"status\":\"PAUSED\"}"));

    assertThat(SyncRequests.fields(anna, GOAL, id))
        .containsEntry("year", 2026)
        .containsEntry("name", "Вес 80")
        .containsEntry("current", 85.5)
        .containsEntry("status", "PAUSED")
        .containsEntry("start", 90.0);
  }

  @Test
  void aGoalMovesOnlyToThisYearOrNext() throws Exception {
    UUID id = UUID.randomUUID();
    SyncRequests.pushApplied(anna, SyncRequests.upsert(GOAL, id, noneGoal(2026, "Читать")));

    SyncRequests.push(
            anna,
            SyncRequests.upsert(GOAL, id, "{\"year\":2025}"),
            SyncRequests.upsert(GOAL, id, "{\"year\":2027}"))
        .andExpect(jsonPath("$.results[*].status", contains("rejected", "applied")))
        .andExpect(jsonPath("$.results[0].code").value("goal.year_out_of_range"));
  }

  @Test
  void aGoalsProgressKindNeverChanges() throws Exception {
    UUID id = UUID.randomUUID();
    SyncRequests.pushApplied(anna, SyncRequests.upsert(GOAL, id, noneGoal(2026, "Читать")));

    SyncRequests.push(
            anna,
            SyncRequests.upsert(
                GOAL, id, "{\"progressKind\":\"NUMBER\",\"start\":0,\"target\":12}"),
            SyncRequests.upsert(GOAL, id, "{\"progressKind\":\"NONE\",\"name\":\"Книги\"}"))
        .andExpect(jsonPath("$.results[*].status", contains("rejected", "applied")))
        .andExpect(jsonPath("$.results[0].code").value("goal.progress_kind_immutable"));

    assertThat(SyncRequests.fields(anna, GOAL, id))
        .containsEntry("progressKind", "NONE")
        .containsEntry("target", null);
  }

  @Test
  void achievingAGoalStampsTheDayAndLeavingAchievedClearsIt() throws Exception {
    UUID id = UUID.randomUUID();
    SyncRequests.pushApplied(anna, SyncRequests.upsert(GOAL, id, noneGoal(2026, "Читать")));

    SyncRequests.pushApplied(anna, SyncRequests.upsert(GOAL, id, status("ACHIEVED")));
    assertThat(SyncRequests.fields(anna, GOAL, id)).containsEntry("achievedOn", "2026-12-10");

    clock.setToday(LocalDate.of(2026, 12, 12));
    SyncRequests.pushApplied(anna, SyncRequests.upsert(GOAL, id, status("ACHIEVED")));
    assertThat(SyncRequests.fields(anna, GOAL, id)).containsEntry("achievedOn", "2026-12-10");

    SyncRequests.pushApplied(anna, SyncRequests.upsert(GOAL, id, status("ACTIVE")));
    assertThat(SyncRequests.fields(anna, GOAL, id)).containsEntry("achievedOn", null);
  }

  @Test
  void aGoalAchievedOfflineKeepsTheDayTheDeviceWrote() throws Exception {
    // Achieved on 30 November on a phone offline, pushed on 2 December: it counts in November.
    UUID id = UUID.randomUUID();
    SyncRequests.pushApplied(anna, SyncRequests.upsert(GOAL, id, noneGoal(2026, "Читать")));
    clock.setToday(LocalDate.of(2026, 12, 2));

    SyncRequests.pushApplied(
        anna,
        SyncRequests.upsert(GOAL, id, "{\"status\":\"ACHIEVED\",\"achievedOn\":\"2026-11-30\"}"));

    assertThat(SyncRequests.fields(anna, GOAL, id)).containsEntry("achievedOn", "2026-11-30");
  }

  @Test
  void aGoalStayingAchievedKeepsItsDayWhateverADeviceWrites() throws Exception {
    UUID id = UUID.randomUUID();
    SyncRequests.pushApplied(anna, SyncRequests.upsert(GOAL, id, noneGoal(2026, "Читать")));
    SyncRequests.pushApplied(
        anna,
        SyncRequests.upsert(GOAL, id, "{\"status\":\"ACHIEVED\",\"achievedOn\":\"2026-12-09\"}"));

    SyncRequests.pushApplied(
        anna,
        SyncRequests.upsert(GOAL, id, "{\"status\":\"ACHIEVED\",\"achievedOn\":\"2026-12-01\"}"));

    assertThat(SyncRequests.fields(anna, GOAL, id)).containsEntry("achievedOn", "2026-12-09");
  }

  @Test
  void aGoalIsAchievedTomorrowAtTheLatest() throws Exception {
    // Today with a day's leeway, as a Check-in's day: a device a day ahead may write tomorrow.
    UUID tomorrow = UUID.randomUUID();
    UUID later = UUID.randomUUID();
    SyncRequests.pushApplied(
        anna,
        SyncRequests.upsert(GOAL, tomorrow, noneGoal(2026, "Читать")),
        SyncRequests.upsert(GOAL, later, noneGoal(2026, "Плавать")));

    SyncRequests.push(
            anna,
            SyncRequests.upsert(
                GOAL, tomorrow, "{\"status\":\"ACHIEVED\",\"achievedOn\":\"2026-12-11\"}"),
            SyncRequests.upsert(
                GOAL, later, "{\"status\":\"ACHIEVED\",\"achievedOn\":\"2026-12-12\"}"),
            SyncRequests.upsert(GOAL, later, "{\"status\":\"ACHIEVED\",\"achievedOn\":\"12.12\"}"))
        .andExpect(jsonPath("$.results[*].status", contains("applied", "rejected", "rejected")))
        .andExpect(
            jsonPath("$.results[1].params.errors[?(@.field=='achievedOn')].code")
                .value("value.invalid"))
        .andExpect(
            jsonPath("$.results[2].params.errors[?(@.field=='achievedOn')].code")
                .value("value.invalid"));

    assertThat(SyncRequests.fields(anna, GOAL, later)).containsEntry("status", "ACTIVE");
  }

  @Test
  void aGoalIsInOneOfItsMembersLifeAreas() throws Exception {
    Browser boris = SyncRequests.loginBoris(mvc, jdbc);
    UUID unknown = UUID.randomUUID();
    String inSport =
        "{\"year\":2026,\"name\":\"Бег\",\"status\":\"ACTIVE\","
            + "\"progressKind\":\"NONE\",\"lifeAreaId\":\"%s\"}";

    SyncRequests.push(
            boris,
            SyncRequests.upsert(GOAL, UUID.randomUUID(), inSport.formatted(sport)),
            SyncRequests.upsert(GOAL, UUID.randomUUID(), inSport.formatted(unknown)))
        .andExpect(jsonPath("$.results[*].code", contains("goals.not_found", "goals.not_found")))
        .andExpect(jsonPath("$.results[0].params.lifeAreaId").value(sport.toString()))
        .andExpect(jsonPath("$.results[1].params.lifeAreaId").value(unknown.toString()));
  }

  @Test
  void aGoalPutInADeletedLifeAreaHasNone() throws Exception {
    SyncRequests.pushApplied(anna, SyncRequests.delete("life_area", sport));
    UUID id = UUID.randomUUID();

    SyncRequests.pushApplied(
        anna,
        SyncRequests.upsert(
            GOAL,
            id,
            "{\"year\":2026,\"name\":\"Бег\",\"status\":\"ACTIVE\","
                + "\"progressKind\":\"NONE\",\"lifeAreaId\":\""
                + sport
                + "\"}"));

    assertThat(SyncRequests.fields(anna, GOAL, id)).containsEntry("lifeAreaId", null);
  }

  @Test
  void deletingALifeAreaMovesItsGoalsOfEveryYearToNone() throws Exception {
    UUID thisYear = UUID.randomUUID();
    UUID nextYear = UUID.randomUUID();
    UUID elsewhere = UUID.randomUUID();
    String goal =
        "{\"year\":%d,\"name\":\"Бег\",\"status\":\"ACTIVE\","
            + "\"progressKind\":\"NONE\",\"lifeAreaId\":%s}";
    SyncRequests.pushApplied(
        anna,
        SyncRequests.upsert(GOAL, thisYear, goal.formatted(2026, "\"" + sport + "\"")),
        SyncRequests.upsert(GOAL, nextYear, goal.formatted(2027, "\"" + sport + "\"")),
        SyncRequests.upsert(GOAL, elsewhere, goal.formatted(2027, "null")));
    long before = SyncRequests.version(SyncRequests.pull(anna, 0));

    SyncRequests.pushApplied(anna, SyncRequests.delete("life_area", sport));

    assertThat(SyncRequests.change(anna, before, GOAL, thisYear)).containsEntry("deleted", false);
    assertThat(SyncRequests.fields(anna, GOAL, thisYear)).containsEntry("lifeAreaId", null);
    assertThat(SyncRequests.fields(anna, GOAL, nextYear)).containsEntry("lifeAreaId", null);
    assertThat(SyncRequests.change(anna, before, GOAL, elsewhere)).isNull();
  }

  @Test
  void aDeletedGoalIsPulledAsATombstone() throws Exception {
    UUID id = UUID.randomUUID();
    SyncRequests.pushApplied(anna, SyncRequests.upsert(GOAL, id, noneGoal(2026, "Читать")));
    long before = SyncRequests.version(SyncRequests.pull(anna, 0));

    SyncRequests.pushApplied(anna, SyncRequests.delete(GOAL, id));

    assertThat(SyncRequests.change(anna, before, GOAL, id)).containsEntry("deleted", true);
  }

  static String status(String status) {
    return "{\"status\":\"" + status + "\"}";
  }

  static String noneGoal(int year, String name) {
    return """
        {"year":%d,"name":"%s","status":"ACTIVE","progressKind":"NONE"}
        """
        .formatted(year, name);
  }

  static String numberGoal(int year, double start, double target) {
    return """
        {"year":%d,"name":"Вес","status":"ACTIVE","progressKind":"NUMBER","start":%s,"target":%s,
         "current":%s,"unit":"кг"}
        """
        .formatted(year, start, target, start);
  }

  static String fromHabitGoal(int year, UUID habitId, int target) {
    return """
        {"year":%d,"name":"Полумарафон","status":"ACTIVE","progressKind":"FROM_HABIT",
         "habitId":"%s","target":%d}
        """
        .formatted(year, habitId, target);
  }

  /** A new daily Habit of Anna's: its id. */
  private UUID habit() throws Exception {
    UUID id = UUID.randomUUID();
    SyncRequests.pushApplied(
        anna,
        SyncRequests.upsert(
            "habit",
            id,
            "{\"name\":\"Бег\",\"period\":\"DAY\",\"timesPerPeriod\":1,"
                + "\"createdOn\":\"2026-12-01\"}"));
    return id;
  }
}
