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
import java.util.HashMap;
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
import org.springframework.lang.Nullable;
import org.springframework.test.web.servlet.MockMvc;

/**
 * Habits (spec #151 "Habits", ticket #160): the {@code habit} table of the push and pull, «N раз в
 * день / неделю / месяц», optionally in a Life area, stopped and resumed with the days it was
 * stopped kept for the Streak; deleting its Life area moves it to «Без сферы», deleting it deletes
 * its Check-ins.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import({PostgresTestcontainer.class, TestClock.Config.class})
class HabitsSyncTest {

  static final String HABIT = "habit";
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
  void aHabitHasANameALifeAreaAPeriodTimesPerPeriodAndWhenItWasCreated() throws Exception {
    UUID id = UUID.randomUUID();

    SyncRequests.pushApplied(
        anna,
        SyncRequests.upsert(
            HABIT,
            id,
            """
            {"name":" Бег ","lifeAreaId":"%s","period":"WEEK","timesPerPeriod":3,
             "createdOn":"2026-12-09"}
            """
                .formatted(sport)));

    assertThat(SyncRequests.fields(anna, HABIT, id))
        .containsEntry("memberId", SyncRequests.memberId(anna))
        .containsEntry("name", "Бег")
        .containsEntry("lifeAreaId", sport.toString())
        .containsEntry("period", "WEEK")
        .containsEntry("timesPerPeriod", 3)
        .containsEntry("stopped", false)
        .containsEntry("stoppedPeriods", List.of())
        .containsEntry("createdOn", "2026-12-09")
        .containsEntry("createdAt", clock.instant().toString());
  }

  @Test
  void aNewHabitNeedsANameAPeriodTimesPerPeriodAndTheDayItWasCreated() throws Exception {
    SyncRequests.push(anna, SyncRequests.upsert(HABIT, UUID.randomUUID(), "{\"name\":\" \"}"))
        .andExpect(jsonPath("$.results[0].code").value("validation.failed"))
        .andExpect(
            jsonPath("$.results[0].params.errors[*].field")
                .value(containsInAnyOrder("name", "period", "timesPerPeriod", "createdOn")));
  }

  @Test
  void timesPerPeriodIsOneADayUpToSevenAWeekAndUpToTwentyEightAMonth() throws Exception {
    SyncRequests.push(
            anna,
            habit(UUID.randomUUID(), "DAY", 1),
            habit(UUID.randomUUID(), "DAY", 2),
            habit(UUID.randomUUID(), "WEEK", 7),
            habit(UUID.randomUUID(), "WEEK", 8),
            habit(UUID.randomUUID(), "WEEK", 0),
            habit(UUID.randomUUID(), "MONTH", 28),
            habit(UUID.randomUUID(), "MONTH", 29),
            habit(UUID.randomUUID(), "MONTH", 1.5))
        .andExpect(
            jsonPath(
                "$.results[*].status",
                contains(
                    "applied",
                    "rejected",
                    "applied",
                    "rejected",
                    "rejected",
                    "applied",
                    "rejected",
                    "rejected")))
        .andExpect(jsonPath("$.results[1].code").value("habit.target_out_of_range"))
        .andExpect(jsonPath("$.results[3].code").value("habit.target_out_of_range"))
        .andExpect(jsonPath("$.results[4].code").value("habit.target_out_of_range"))
        .andExpect(jsonPath("$.results[6].code").value("habit.target_out_of_range"))
        .andExpect(jsonPath("$.results[7].code").value("habit.target_out_of_range"));
  }

  @Test
  void changingThePeriodChecksTimesPerPeriodAgainstIt() throws Exception {
    UUID id = UUID.randomUUID();
    SyncRequests.pushApplied(anna, habit(id, "MONTH", 12));

    SyncRequests.push(anna, SyncRequests.upsert(HABIT, id, "{\"period\":\"WEEK\"}"))
        .andExpect(jsonPath("$.results[0].code").value("habit.target_out_of_range"));
    SyncRequests.pushApplied(
        anna, SyncRequests.upsert(HABIT, id, "{\"period\":\"WEEK\",\"timesPerPeriod\":2}"));

    assertThat(SyncRequests.fields(anna, HABIT, id))
        .containsEntry("period", "WEEK")
        .containsEntry("timesPerPeriod", 2);
  }

  @Test
  void stoppingAndResumingKeepsTheDaysItWasStopped() throws Exception {
    UUID id = UUID.randomUUID();
    SyncRequests.pushApplied(anna, habit(id, "DAY", 1));

    SyncRequests.pushApplied(
        anna,
        SyncRequests.upsert(
            HABIT,
            id,
            """
            {"stopped":true,"stoppedPeriods":[{"from":"2026-11-02","to":"2026-11-08"},
             {"from":"2026-12-10","to":null}]}
            """));

    assertThat(SyncRequests.fields(anna, HABIT, id))
        .containsEntry("stopped", true)
        .containsEntry(
            "stoppedPeriods",
            List.of(stoppedPeriod("2026-11-02", "2026-11-08"), stoppedPeriod("2026-12-10", null)));
  }

  @Test
  void aStoppedPeriodIsFromADayToTheSameOrALaterOneOrOpen() throws Exception {
    UUID id = UUID.randomUUID();
    SyncRequests.pushApplied(anna, habit(id, "DAY", 1));

    SyncRequests.push(
            anna,
            SyncRequests.upsert(
                HABIT,
                id,
                "{\"stoppedPeriods\":[{\"from\":\"2026-11-08\",\"to\":\"2026-11-02\"}]}"),
            SyncRequests.upsert(HABIT, id, "{\"stoppedPeriods\":[{\"to\":\"2026-11-02\"}]}"),
            SyncRequests.upsert(HABIT, id, "{\"stoppedPeriods\":\"2026-11-02\"}"),
            SyncRequests.upsert(HABIT, id, "{\"stoppedPeriods\":null}"))
        .andExpect(
            jsonPath(
                "$.results[*].params.errors[0].field",
                contains("stoppedPeriods", "stoppedPeriods", "stoppedPeriods", "stoppedPeriods")));
  }

  @Test
  void aHabitInADeletedLifeAreaIsInNone() throws Exception {
    UUID before = UUID.randomUUID();
    SyncRequests.pushApplied(anna, habitIn(before, sport));

    SyncRequests.pushApplied(anna, SyncRequests.delete("life_area", sport));
    UUID after = UUID.randomUUID();
    SyncRequests.pushApplied(anna, habitIn(after, sport));

    assertThat(SyncRequests.fields(anna, HABIT, before)).containsEntry("lifeAreaId", null);
    assertThat(SyncRequests.fields(anna, HABIT, after)).containsEntry("lifeAreaId", null);
  }

  @Test
  void aHabitInAnotherMembersOrAnUnknownLifeAreaIsNotFound() throws Exception {
    Browser boris = SyncRequests.loginBoris(mvc, jdbc);
    UUID unknown = UUID.randomUUID();

    SyncRequests.push(boris, habitIn(UUID.randomUUID(), sport), habitIn(UUID.randomUUID(), unknown))
        .andExpect(jsonPath("$.results[*].code", contains("goals.not_found", "goals.not_found")))
        .andExpect(jsonPath("$.results[1].params.lifeAreaId").value(unknown.toString()));
  }

  @Test
  void deletingAHabitDeletesItsCheckIns() throws Exception {
    UUID jogging = UUID.randomUUID();
    UUID read = UUID.randomUUID();
    SyncRequests.pushApplied(anna, habit(jogging, "DAY", 1), habit(read, "DAY", 1));
    UUID joggedMonday = UUID.randomUUID();
    UUID joggedTuesday = UUID.randomUUID();
    UUID readMonday = UUID.randomUUID();
    SyncRequests.pushApplied(
        anna,
        CheckInsSyncTest.checkIn(joggedMonday, jogging, "2026-12-07"),
        CheckInsSyncTest.checkIn(joggedTuesday, jogging, "2026-12-08"),
        CheckInsSyncTest.checkIn(readMonday, read, "2026-12-07"));
    long before = SyncRequests.version(SyncRequests.pull(anna, 0));

    SyncRequests.pushApplied(anna, SyncRequests.delete(HABIT, jogging));

    assertThat(SyncRequests.change(anna, before, HABIT, jogging)).containsEntry("deleted", true);
    assertThat(SyncRequests.change(anna, before, "check_in", joggedMonday))
        .containsEntry("deleted", true);
    assertThat(SyncRequests.change(anna, before, "check_in", joggedTuesday))
        .containsEntry("deleted", true);
    assertThat(SyncRequests.change(anna, before, "check_in", readMonday)).isNull();
  }

  @Test
  void deletingAHabitTurnsTheGoalsCountingItIntoNumberGoalsWithTheirCheckIns() throws Exception {
    UUID jogging = UUID.randomUUID();
    UUID read = UUID.randomUUID();
    SyncRequests.pushApplied(anna, habit(jogging, "DAY", 1), habit(read, "DAY", 1));
    UUID thisYear = UUID.randomUUID();
    UUID nextYear = UUID.randomUUID();
    UUID reading = UUID.randomUUID();
    SyncRequests.pushApplied(
        anna,
        SyncRequests.upsert(GOAL, thisYear, GoalsSyncTest.fromHabitGoal(2026, jogging, 100)),
        SyncRequests.upsert(GOAL, nextYear, GoalsSyncTest.fromHabitGoal(2027, jogging, 150)),
        SyncRequests.upsert(GOAL, reading, GoalsSyncTest.fromHabitGoal(2026, read, 50)));
    UUID unchecked = UUID.randomUUID();
    SyncRequests.pushApplied(
        anna,
        CheckInsSyncTest.checkIn(UUID.randomUUID(), jogging, "2025-12-31"),
        CheckInsSyncTest.checkIn(UUID.randomUUID(), jogging, "2026-01-01"),
        CheckInsSyncTest.checkIn(UUID.randomUUID(), jogging, "2026-12-07"),
        CheckInsSyncTest.checkIn(UUID.randomUUID(), jogging, "2026-12-11"),
        CheckInsSyncTest.checkIn(unchecked, jogging, "2026-12-08"),
        CheckInsSyncTest.checkIn(UUID.randomUUID(), read, "2026-12-07"));
    SyncRequests.pushApplied(anna, SyncRequests.delete("check_in", unchecked));
    long before = SyncRequests.version(SyncRequests.pull(anna, 0));

    SyncRequests.pushApplied(anna, SyncRequests.delete(HABIT, jogging));

    assertThat(SyncRequests.fields(anna, GOAL, thisYear))
        .containsEntry("progressKind", "NUMBER")
        .containsEntry("start", 0.0)
        .containsEntry("target", 100.0)
        .containsEntry("current", 3.0)
        .containsEntry("unit", null)
        .containsEntry("habitId", null);
    assertThat(SyncRequests.fields(anna, GOAL, nextYear))
        .containsEntry("progressKind", "NUMBER")
        .containsEntry("start", 0.0)
        .containsEntry("target", 150.0)
        .containsEntry("current", 0.0);
    assertThat(SyncRequests.change(anna, before, GOAL, thisYear))
        .as("a device that had synced pulls the converted Goal")
        .isNotNull();
    assertThat(SyncRequests.change(anna, before, GOAL, reading)).isNull();
    SyncRequests.push(
            anna, SyncRequests.upsert(GOAL, thisYear, "{\"progressKind\":\"FROM_HABIT\"}"))
        .andExpect(jsonPath("$.results[0].code").value("goal.progress_kind_immutable"));
  }

  @Test
  void aDeletedHabitStaysDeleted() throws Exception {
    UUID id = UUID.randomUUID();
    SyncRequests.pushApplied(anna, habit(id, "DAY", 1));
    SyncRequests.pushApplied(anna, SyncRequests.delete(HABIT, id));

    SyncRequests.push(anna, SyncRequests.upsert(HABIT, id, "{\"name\":\"Плавание\"}"))
        .andExpect(jsonPath("$.results[0].status").value("ignored"));
  }

  /** A stopped period as the pull sends it: {@code to} is {@code null} while it lasts. */
  static Map<String, Object> stoppedPeriod(String from, @Nullable String to) {
    Map<String, Object> period = new HashMap<>();
    period.put("from", from);
    period.put("to", to);
    return period;
  }

  private static String habit(UUID id, String period, double timesPerPeriod) {
    return SyncRequests.upsert(
        HABIT,
        id,
        """
        {"name":"Бег","period":"%s","timesPerPeriod":%s,"createdOn":"2026-12-01"}
        """
            .formatted(
                period,
                timesPerPeriod == Math.rint(timesPerPeriod)
                    ? String.valueOf((int) timesPerPeriod)
                    : String.valueOf(timesPerPeriod)));
  }

  static String habitIn(UUID id, UUID lifeAreaId) {
    return SyncRequests.upsert(
        HABIT,
        id,
        """
        {"name":"Бег","lifeAreaId":"%s","period":"DAY","timesPerPeriod":1,
         "createdOn":"2026-12-01"}
        """
            .formatted(lifeAreaId));
  }
}
