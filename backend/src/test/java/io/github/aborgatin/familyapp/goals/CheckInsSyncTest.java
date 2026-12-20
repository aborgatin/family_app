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
 * Check-ins (spec #151 "Habits", ticket #160): the {@code check_in} table of the push and pull, a
 * Habit done on one day. Its id is derived from the Habit and the day (UUID v5), so two devices
 * checking in the same day push the same row; unchecking deletes it, checking in again restores it.
 * Any past day, and today with a day's leeway in the server's time zone; no day in the future.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import({PostgresTestcontainer.class, TestClock.Config.class})
class CheckInsSyncTest {

  static final String CHECK_IN = "check_in";

  @Autowired MockMvc mvc;
  @Autowired JdbcTemplate jdbc;
  @Autowired TestClock clock;

  Browser anna;
  UUID jogging;

  @BeforeEach
  void annaWithAHabit() throws Exception {
    FreshInstallation.reset(jdbc);
    clock.setToday(LocalDate.of(2026, 12, 10));
    anna = SyncRequests.bootstrapAnna(mvc);
    jogging = UUID.randomUUID();
    SyncRequests.pushApplied(
        anna,
        SyncRequests.upsert(
            "habit",
            jogging,
            "{\"name\":\"Бег\",\"period\":\"WEEK\",\"timesPerPeriod\":3,\"createdOn\":\"2026-12-01\"}"));
  }

  @Test
  void aCheckInIsAHabitDoneOnADay() throws Exception {
    UUID id = UUID.randomUUID();

    SyncRequests.pushApplied(anna, checkIn(id, jogging, "2026-12-09"));

    assertThat(SyncRequests.fields(anna, CHECK_IN, id))
        .containsEntry("memberId", SyncRequests.memberId(anna))
        .containsEntry("habitId", jogging.toString())
        .containsEntry("day", "2026-12-09");
  }

  @Test
  void twoOfflineDevicesCheckingInTheSameDayMakeOneRow() throws Exception {
    // Both devices derive the id from the Habit and the day (UUID v5), so they push the same one.
    Browser annasLaptop = SyncRequests.loginAnna(mvc);
    UUID id = UUID.randomUUID();

    SyncRequests.pushApplied(anna, checkIn(id, jogging, "2026-12-09"));
    SyncRequests.pushApplied(annasLaptop, checkIn(id, jogging, "2026-12-09"));

    assertThat(SyncRequests.changes(anna, CHECK_IN)).hasSize(1);
    assertThat(SyncRequests.fields(annasLaptop, CHECK_IN, id)).containsEntry("day", "2026-12-09");
  }

  @Test
  void uncheckingDeletesItAndCheckingInAgainRestoresIt() throws Exception {
    UUID id = UUID.randomUUID();
    SyncRequests.pushApplied(anna, checkIn(id, jogging, "2026-12-09"));
    long before = SyncRequests.version(SyncRequests.pull(anna, 0));

    SyncRequests.pushApplied(anna, SyncRequests.delete(CHECK_IN, id));
    assertThat(SyncRequests.change(anna, before, CHECK_IN, id)).containsEntry("deleted", true);

    SyncRequests.pushApplied(anna, checkIn(id, jogging, "2026-12-09"));
    assertThat(SyncRequests.fields(anna, CHECK_IN, id)).containsEntry("day", "2026-12-09");
  }

  @Test
  void aSecondCheckInOfTheSameDayUnderAnotherIdIsIgnored() throws Exception {
    SyncRequests.pushApplied(anna, checkIn(UUID.randomUUID(), jogging, "2026-12-09"));
    UUID other = UUID.randomUUID();

    SyncRequests.push(anna, checkIn(other, jogging, "2026-12-09"))
        .andExpect(jsonPath("$.results[0].status").value("ignored"));

    assertThat(SyncRequests.change(anna, 0, CHECK_IN, other)).isNull();
  }

  @Test
  void anyPastDayAndTodayWithADaysLeewayCanBeCheckedInButNotTheFuture() throws Exception {
    SyncRequests.push(
            anna,
            checkIn(UUID.randomUUID(), jogging, "2020-01-01"),
            checkIn(UUID.randomUUID(), jogging, "2026-12-10"),
            checkIn(UUID.randomUUID(), jogging, "2026-12-11"),
            checkIn(UUID.randomUUID(), jogging, "2026-12-12"))
        .andExpect(
            jsonPath("$.results[*].status", contains("applied", "applied", "applied", "rejected")))
        .andExpect(jsonPath("$.results[3].code").value("check_in.day_out_of_range"));
  }

  @Test
  void aNewCheckInNeedsAHabitAndADay() throws Exception {
    SyncRequests.push(
            anna,
            SyncRequests.upsert(CHECK_IN, UUID.randomUUID(), "{}"),
            SyncRequests.upsert(
                CHECK_IN,
                UUID.randomUUID(),
                "{\"habitId\":\"%s\",\"day\":\"9 дек\"}".formatted(jogging)))
        .andExpect(
            jsonPath("$.results[0].params.errors[*].field")
                .value(containsInAnyOrder("habitId", "day")))
        .andExpect(jsonPath("$.results[1].params.errors[0].field").value("day"));
  }

  @Test
  void aCheckInOfADeletedHabitIsIgnoredAndOneOfAnotherMembersOrAnUnknownOneIsNotFound()
      throws Exception {
    UUID checkedIn = UUID.randomUUID();
    SyncRequests.pushApplied(anna, checkIn(checkedIn, jogging, "2026-12-09"));
    SyncRequests.pushApplied(anna, SyncRequests.delete("habit", jogging));
    Browser boris = SyncRequests.loginBoris(mvc, jdbc);
    UUID unknown = UUID.randomUUID();

    SyncRequests.push(
            anna,
            checkIn(UUID.randomUUID(), jogging, "2026-12-10"),
            checkIn(checkedIn, jogging, "2026-12-09"))
        .andExpect(jsonPath("$.results[*].status", contains("ignored", "ignored")));
    SyncRequests.push(
            boris,
            checkIn(UUID.randomUUID(), jogging, "2026-12-10"),
            checkIn(UUID.randomUUID(), unknown, "2026-12-10"))
        .andExpect(jsonPath("$.results[*].code", contains("goals.not_found", "goals.not_found")))
        .andExpect(jsonPath("$.results[1].params.habitId").value(unknown.toString()));
  }

  static String checkIn(UUID id, UUID habitId, String day) {
    return SyncRequests.upsert(
        CHECK_IN, id, "{\"habitId\":\"%s\",\"day\":\"%s\"}".formatted(habitId, day));
  }
}
