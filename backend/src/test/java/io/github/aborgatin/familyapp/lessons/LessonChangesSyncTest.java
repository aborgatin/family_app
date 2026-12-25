package io.github.aborgatin.familyapp.lessons;

import static io.github.aborgatin.familyapp.LessonOperations.CHANGE;
import static io.github.aborgatin.familyapp.LessonOperations.COURSE;
import static io.github.aborgatin.familyapp.LessonOperations.addedLesson;
import static io.github.aborgatin.familyapp.LessonOperations.cancelledLesson;
import static io.github.aborgatin.familyapp.LessonOperations.changedLesson;
import static io.github.aborgatin.familyapp.LessonOperations.courseOf;
import static io.github.aborgatin.familyapp.LessonOperations.movedLesson;
import static io.github.aborgatin.familyapp.SyncRequests.pushApplied;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.entry;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.everyItem;
import static org.hamcrest.Matchers.is;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;

import io.github.aborgatin.familyapp.Browser;
import io.github.aborgatin.familyapp.FreshInstallation;
import io.github.aborgatin.familyapp.PostgresTestcontainer;
import io.github.aborgatin.familyapp.SyncRequests;
import io.github.aborgatin.familyapp.TestClock;
import io.github.aborgatin.familyapp.sync.NameBasedId;
import java.time.LocalDate;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

/**
 * Cancelled, moved and added Lessons through the sync push and pull (spec #330, ticket #335): the
 * {@code lesson_change} table. Two {@code Browser}s play Anna's phone and Boris's phone; every test
 * starts on Friday, 25 December 2026, with Маша's Course «Плавание» from 1 December.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import({PostgresTestcontainer.class, TestClock.Config.class})
class LessonChangesSyncTest {

  static final String FIRST_DAY = "2026-12-01";
  static final String TODAY = "2026-12-25";
  static final String TUESDAY = "2026-12-29";

  @Autowired MockMvc mvc;
  @Autowired JdbcTemplate jdbc;
  @Autowired TestClock clock;

  Browser anna;
  Browser boris;
  String annaId;
  final UUID masha = UUID.randomUUID();
  final UUID swimming = UUID.randomUUID();
  final UUID onTuesday = NameBasedId.of(swimming, TUESDAY);
  final UUID added = UUID.randomUUID();

  @BeforeEach
  void mashaSwims() throws Exception {
    clock.setToday(LocalDate.parse(TODAY));
    FreshInstallation.reset(jdbc);
    anna = SyncRequests.bootstrapAnna(mvc);
    boris = SyncRequests.loginBoris(mvc, jdbc);
    annaId = SyncRequests.memberId(anna);
    pushApplied(
        anna,
        SyncRequests.upsert("child", masha, "{\"name\":\"Маша\",\"color\":\"coral\"}"),
        courseOf("childId", masha, swimming, "Плавание", FIRST_DAY));
  }

  @Test
  void aCancelledAMovedAndAnAddedLessonReachBothMembers() throws Exception {
    pushApplied(
        boris,
        cancelledLesson(swimming, "2026-12-22", true),
        movedLesson(swimming, TUESDAY, "2026-12-31"),
        addedLesson(added, swimming, "2027-01-02"));

    for (Browser member : new Browser[] {anna, boris}) {
      assertThat(SyncRequests.fields(member, CHANGE, NameBasedId.of(swimming, "2026-12-22")))
          .containsOnly(
              entry("courseId", swimming.toString()),
              entry("scheduledDay", "2026-12-22"),
              entry("day", "2026-12-22"),
              entry("cancelled", true),
              entry("stillCounts", true));
      assertThat(SyncRequests.fields(member, CHANGE, onTuesday))
          .containsOnly(
              entry("courseId", swimming.toString()),
              entry("scheduledDay", TUESDAY),
              entry("day", "2026-12-31"),
              entry("cancelled", false),
              entry("stillCounts", false));
      assertThat(SyncRequests.fields(member, CHANGE, added))
          .containsOnly(
              entry("courseId", swimming.toString()),
              entry("scheduledDay", null),
              entry("day", "2027-01-02"),
              entry("cancelled", false),
              entry("stillCounts", false));
    }
  }

  @Test
  void twoDevicesChangingTheSameLessonMakeOneRowAndTheLastWins() throws Exception {
    pushApplied(anna, movedLesson(swimming, TUESDAY, "2026-12-31"));
    pushApplied(boris, cancelledLesson(swimming, TUESDAY, false));

    assertThat(SyncRequests.changes(anna, CHANGE)).hasSize(1);
    assertThat(SyncRequests.fields(anna, CHANGE, onTuesday))
        .containsEntry("day", TUESDAY)
        .containsEntry("cancelled", true);
  }

  @Test
  void anUpsertSetsOnlyTheFieldsItCarries() throws Exception {
    pushApplied(anna, movedLesson(swimming, TUESDAY, "2026-12-31"));

    pushApplied(
        boris, SyncRequests.upsert(CHANGE, onTuesday, "{\"cancelled\":true,\"stillCounts\":true}"));
    assertThat(SyncRequests.fields(anna, CHANGE, onTuesday))
        .containsEntry("day", "2026-12-31")
        .containsEntry("cancelled", true)
        .containsEntry("stillCounts", true);

    pushApplied(anna, SyncRequests.upsert(CHANGE, onTuesday, "{\"day\":\"2027-01-03\"}"));
    assertThat(SyncRequests.fields(boris, CHANGE, onTuesday))
        .containsEntry("day", "2027-01-03")
        .containsEntry("cancelled", true);
  }

  @Test
  void onlyACancelledLessonCanBeSaidToStillCount() throws Exception {
    pushApplied(anna, cancelledLesson(swimming, TUESDAY, true));

    pushApplied(boris, SyncRequests.upsert(CHANGE, onTuesday, "{\"cancelled\":false}"));

    assertThat(SyncRequests.fields(anna, CHANGE, onTuesday))
        .containsEntry("cancelled", false)
        .containsEntry("stillCounts", false);
  }

  @Test
  void anUndoneChangeCanBeMadeAgain() throws Exception {
    pushApplied(anna, movedLesson(swimming, TUESDAY, "2026-12-31"));
    pushApplied(boris, SyncRequests.delete(CHANGE, onTuesday));
    assertThat(SyncRequests.fields(anna, CHANGE, onTuesday)).isNull();

    pushApplied(anna, cancelledLesson(swimming, TUESDAY, false));

    assertThat(SyncRequests.fields(boris, CHANGE, onTuesday))
        .containsEntry("day", TUESDAY)
        .containsEntry("cancelled", true);
  }

  @Test
  void aDeletedAddedLessonStaysDeleted() throws Exception {
    pushApplied(anna, addedLesson(added, swimming, TODAY));
    pushApplied(boris, SyncRequests.delete(CHANGE, added));

    SyncRequests.push(
            anna,
            SyncRequests.upsert(CHANGE, added, "{\"day\":\"2026-12-26\"}"),
            addedLesson(added, swimming, TODAY))
        .andExpect(jsonPath("$.results[*].status", contains("ignored", "ignored")));

    assertThat(SyncRequests.fields(anna, CHANGE, added)).isNull();
  }

  @ParameterizedTest
  @ValueSource(strings = {FIRST_DAY, "2027-12-25", "2027-12-26"})
  void aLessonMayBeAddedOrMovedFromTheFirstDayToAYearAhead(String day) throws Exception {
    // A day more is another device's calendar.
    pushApplied(anna, addedLesson(added, swimming, day), movedLesson(swimming, TUESDAY, day));

    assertThat(SyncRequests.fields(boris, CHANGE, added)).containsEntry("day", day);
    assertThat(SyncRequests.fields(boris, CHANGE, onTuesday)).containsEntry("day", day);
  }

  @ParameterizedTest
  @CsvSource(
      delimiter = '|',
      value = {
        "day         | \"2026-11-30\"",
        "day         | \"2027-12-27\"",
        "day         | \"завтра\"",
        "day         | null",
        "cancelled   | null",
        "cancelled   | \"да\"",
        "stillCounts | null",
      })
  void aValuePastItsLimitIsRejectedNewOrChanged(String field, String value) throws Exception {
    pushApplied(anna, addedLesson(added, swimming, TODAY));
    String fields = ",\"%s\":%s".formatted(field, value);

    SyncRequests.push(
            anna,
            changedLesson(swimming, TUESDAY, TUESDAY, fields),
            SyncRequests.upsert(CHANGE, added, "{%s}".formatted(fields.substring(1))))
        .andExpect(jsonPath("$.results[*].status", contains("rejected", "rejected")))
        .andExpect(jsonPath("$.results[*].code", everyItem(is("validation.failed"))))
        .andExpect(jsonPath("$.results[*].params.errors[*].field", contains(field, field)));

    assertThat(SyncRequests.changes(anna, CHANGE)).hasSize(1);
  }

  @Test
  void aLessonJustPastAYearAheadCanBeCancelledOnItsOwnDay() throws Exception {
    // A schedule from a year ahead has its first Lesson up to a week later.
    pushApplied(anna, cancelledLesson(swimming, "2027-12-31", false));

    assertThat(SyncRequests.changes(boris, CHANGE)).hasSize(1);
  }

  @Test
  void theScheduledDayIsTheOneOfTheIdFromTheFirstDayOnAndStays() throws Exception {
    pushApplied(
        anna, movedLesson(swimming, TUESDAY, "2026-12-31"), addedLesson(added, swimming, TODAY));

    SyncRequests.push(
            anna,
            // Another Lesson's id, one before the Course began, one no schedule reaches.
            SyncRequests.upsert(
                CHANGE,
                UUID.randomUUID(),
                "{\"courseId\":\"%s\",\"scheduledDay\":\"%s\",\"day\":\"%s\"}"
                    .formatted(swimming, TUESDAY, TUESDAY)),
            cancelledLesson(swimming, "2026-11-30", false),
            cancelledLesson(swimming, "9999-12-31", false),
            SyncRequests.upsert(CHANGE, onTuesday, "{\"scheduledDay\":\"2026-12-30\"}"),
            SyncRequests.upsert(CHANGE, onTuesday, "{\"scheduledDay\":null}"),
            SyncRequests.upsert(CHANGE, added, "{\"scheduledDay\":\"%s\"}".formatted(TODAY)))
        .andExpect(jsonPath("$.results.length()").value(6))
        .andExpect(jsonPath("$.results[*].code", everyItem(is("validation.failed"))))
        .andExpect(
            jsonPath(
                "$.results[*].params.errors[0].field",
                contains(
                    "id",
                    "scheduledDay",
                    "scheduledDay",
                    "scheduledDay",
                    "scheduledDay",
                    "scheduledDay")));
  }

  @Test
  void aNewChangeNeedsItsDayAndItsCourse() throws Exception {
    SyncRequests.push(
            anna,
            SyncRequests.upsert(CHANGE, added, "{\"courseId\":\"%s\"}".formatted(swimming)),
            addedLesson(added, UUID.randomUUID(), TODAY))
        .andExpect(
            jsonPath("$.results[*].code", contains("validation.failed", "lessons.not_found")))
        .andExpect(jsonPath("$.results[0].params.errors[*].field", contains("day")))
        .andExpect(jsonPath("$.results[0].params.errors[*].code", contains("required")));
  }

  @Test
  void theSamePushAgainLeavesTheSameRows() throws Exception {
    String[] operations = {
      cancelledLesson(swimming, "2026-12-22", true), addedLesson(added, swimming, TODAY)
    };
    pushApplied(anna, operations);
    pushApplied(anna, operations);

    assertThat(SyncRequests.changes(anna, CHANGE)).hasSize(2);
  }

  @Test
  void theChangesOfAMembersOwnCourseAreTheirsAlone() throws Exception {
    UUID ceramics = UUID.randomUUID();
    pushApplied(
        anna,
        courseOf("memberId", annaId, ceramics, "Керамика", FIRST_DAY),
        addedLesson(added, ceramics, TODAY));

    SyncRequests.push(
            boris,
            SyncRequests.upsert(CHANGE, added, "{\"cancelled\":true}"),
            SyncRequests.delete(CHANGE, added),
            cancelledLesson(ceramics, TODAY, false))
        .andExpect(jsonPath("$.results.length()").value(3))
        .andExpect(jsonPath("$.results[*].code", everyItem(is("lessons.not_found"))));

    assertThat(SyncRequests.change(boris, 0, CHANGE, added)).isNull();
    assertThat(SyncRequests.fields(anna, CHANGE, added)).containsEntry("cancelled", false);
  }

  @Test
  void deletingTheCourseOrItsChildDeletesItsChanges() throws Exception {
    UUID chess = UUID.randomUUID();
    UUID atChess = UUID.randomUUID();
    pushApplied(
        anna,
        movedLesson(swimming, TUESDAY, "2026-12-31"),
        courseOf("childId", masha, chess, "Шахматы", FIRST_DAY),
        addedLesson(atChess, chess, TODAY));

    pushApplied(anna, SyncRequests.delete(COURSE, swimming));

    assertThat(SyncRequests.fields(boris, CHANGE, onTuesday)).isNull();
    assertThat(SyncRequests.fields(boris, CHANGE, atChess)).isNotNull();
    // Not brought back by its name-based id either.
    SyncRequests.push(boris, cancelledLesson(swimming, TUESDAY, false))
        .andExpect(jsonPath("$.results[0].status").value("ignored"));

    pushApplied(anna, SyncRequests.delete("child", masha));
    assertThat(SyncRequests.fields(boris, CHANGE, atChess)).isNull();
  }
}
