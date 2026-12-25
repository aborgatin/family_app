package io.github.aborgatin.familyapp.lessons;

import static io.github.aborgatin.familyapp.LessonOperations.BREAK;
import static io.github.aborgatin.familyapp.LessonOperations.COURSE;
import static io.github.aborgatin.familyapp.LessonOperations.courseBreak;
import static io.github.aborgatin.familyapp.LessonOperations.courseOf;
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
import java.time.LocalDate;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

/**
 * Breaks through the sync push and pull (spec #330, ticket #337): the {@code course_break} table.
 * Two {@code Browser}s play Anna's phone and Boris's phone; every test starts on Friday, 25
 * December 2026, with Маша's Course «Плавание» from 1 December.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import({PostgresTestcontainer.class, TestClock.Config.class})
class BreaksSyncTest {

  static final String FIRST_DAY = "2026-12-01";
  static final String TODAY = "2026-12-25";

  @Autowired MockMvc mvc;
  @Autowired JdbcTemplate jdbc;
  @Autowired TestClock clock;

  Browser anna;
  Browser boris;
  String annaId;
  final UUID masha = UUID.randomUUID();
  final UUID swimming = UUID.randomUUID();
  final UUID holidays = UUID.randomUUID();
  final UUID other = UUID.randomUUID();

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
  void aBreakReachesBothMembersAndEitherChangesIt() throws Exception {
    pushApplied(anna, courseBreak(holidays, swimming, "2027-01-02", "2027-01-10"));

    for (Browser member : new Browser[] {anna, boris}) {
      assertThat(SyncRequests.fields(member, BREAK, holidays))
          .containsOnly(
              entry("courseId", swimming.toString()),
              entry("firstDay", "2027-01-02"),
              entry("lastDay", "2027-01-10"));
    }

    pushApplied(boris, SyncRequests.upsert(BREAK, holidays, "{\"lastDay\":null}"));
    assertThat(SyncRequests.fields(anna, BREAK, holidays))
        .containsEntry("firstDay", "2027-01-02")
        .containsEntry("lastDay", null);
    pushApplied(anna, SyncRequests.upsert(BREAK, holidays, "{\"firstDay\":\"2027-01-03\"}"));
    assertThat(SyncRequests.fields(boris, BREAK, holidays)).containsEntry("firstDay", "2027-01-03");
  }

  @Test
  void aBreakMayLastOneDayAndNeedsNoLastOne() throws Exception {
    pushApplied(anna, courseBreak(holidays, swimming, TODAY, TODAY));
    pushApplied(
        anna,
        SyncRequests.delete(BREAK, holidays),
        SyncRequests.upsert(
            BREAK, other, "{\"courseId\":\"%s\",\"firstDay\":\"%s\"}".formatted(swimming, TODAY)));

    assertThat(SyncRequests.fields(boris, BREAK, other)).containsEntry("lastDay", null);
  }

  @ParameterizedTest
  @CsvSource(
      delimiter = '|',
      value = {
        // One day more than a year ahead is another device's calendar.
        "firstDay | \"2026-12-01\" | \"2026-11-30\"",
        "firstDay | \"2027-01-02\" | \"завтра\"",
        "firstDay | \"2027-01-02\" | null",
        "lastDay  | \"2027-01-02\" | \"2027-01-01\"",
        "lastDay  | \"2027-12-26\" | \"2027-12-27\"",
        "lastDay  | null           | \"завтра\"",
      })
  void itsDaysAreInOrderFromTheCoursesFirstOneToAYearAhead(String field, String good, String bad)
      throws Exception {
    pushApplied(anna, courseBreak(holidays, swimming, "2027-01-02", "2027-01-10"));
    String fields = "{\"%s\":%s}";

    pushApplied(anna, SyncRequests.upsert(BREAK, holidays, fields.formatted(field, good)));
    SyncRequests.push(anna, SyncRequests.upsert(BREAK, holidays, fields.formatted(field, bad)))
        .andExpect(jsonPath("$.results[0].code").value("validation.failed"))
        .andExpect(jsonPath("$.results[0].params.errors[*].field", contains(field)));
  }

  @Test
  void theFirstDayNeverPassesTheLastOne() throws Exception {
    pushApplied(anna, courseBreak(holidays, swimming, "2027-01-02", "2027-01-10"));
    pushApplied(anna, SyncRequests.upsert(BREAK, holidays, "{\"firstDay\":\"2027-01-10\"}"));

    SyncRequests.push(anna, SyncRequests.upsert(BREAK, holidays, "{\"firstDay\":\"2027-01-11\"}"))
        .andExpect(jsonPath("$.results[0].params.errors[*].field", contains("lastDay")));
  }

  @Test
  void aBreakWithoutAnEndStartsAtMostAYearAhead() throws Exception {
    SyncRequests.push(
            anna,
            courseBreak(holidays, swimming, "2027-12-27", null),
            SyncRequests.upsert(BREAK, holidays, "{\"courseId\":\"%s\"}".formatted(swimming)))
        .andExpect(jsonPath("$.results.length()").value(2))
        .andExpect(jsonPath("$.results[*].code", everyItem(is("validation.failed"))))
        .andExpect(
            jsonPath("$.results[*].params.errors[*].field", contains("firstDay", "firstDay")));
    pushApplied(anna, courseBreak(holidays, swimming, "2027-12-26", null));
  }

  @ParameterizedTest
  @CsvSource(
      nullValues = "null",
      value = {"2026-12-20,null", "2026-12-20,2026-12-26", "2027-02-01,2027-02-05"})
  void aCourseHasOneCurrentOrFutureBreakAtATime(String firstDay, String lastDay) throws Exception {
    pushApplied(anna, courseBreak(holidays, swimming, firstDay, lastDay));

    SyncRequests.push(boris, courseBreak(other, swimming, "2027-01-02", "2027-01-10"))
        .andExpect(jsonPath("$.results[0].status").value("rejected"))
        .andExpect(jsonPath("$.results[0].code").value("course_break.exists"));
    assertThat(SyncRequests.changes(anna, BREAK)).hasSize(1);

    // The one there is still changes, another Course has its own, and once it is gone there is
    // room.
    UUID chess = UUID.randomUUID();
    pushApplied(
        anna,
        courseBreak(holidays, swimming, "2027-01-04", null),
        courseOf("childId", masha, chess, "Шахматы", FIRST_DAY),
        courseBreak(UUID.randomUUID(), chess, "2027-01-02", null),
        SyncRequests.delete(BREAK, holidays),
        courseBreak(other, swimming, "2027-01-02", "2027-01-10"));
  }

  @Test
  void anEndedBreakStaysBesideANewOneAndNeverBecomesASecondCurrentOne() throws Exception {
    pushApplied(
        anna,
        courseBreak(holidays, swimming, "2026-12-10", "2026-12-24"),
        courseBreak(other, swimming, "2027-01-02", null));

    assertThat(SyncRequests.changes(boris, BREAK)).hasSize(2);
    SyncRequests.push(boris, SyncRequests.upsert(BREAK, holidays, "{\"lastDay\":\"2027-01-01\"}"))
        .andExpect(jsonPath("$.results[0].code").value("course_break.exists"));
    // Where another device is a day ahead, today's last day is over too.
    pushApplied(boris, SyncRequests.upsert(BREAK, holidays, "{\"lastDay\":\"2026-12-25\"}"));
  }

  @Test
  void aRemovedBreakStaysRemovedAndTheSamePushAgainChangesNothing() throws Exception {
    String operation = courseBreak(holidays, swimming, "2027-01-02", null);
    pushApplied(anna, operation);
    pushApplied(anna, operation);
    assertThat(SyncRequests.changes(boris, BREAK)).hasSize(1);

    pushApplied(boris, SyncRequests.delete(BREAK, holidays));
    SyncRequests.push(anna, operation).andExpect(jsonPath("$.results[0].status").value("ignored"));
    assertThat(SyncRequests.fields(anna, BREAK, holidays)).isNull();
  }

  @Test
  void theBreaksOfAMembersOwnCourseAreTheirsAlone() throws Exception {
    UUID ceramics = UUID.randomUUID();
    pushApplied(
        anna,
        courseOf("memberId", annaId, ceramics, "Керамика", FIRST_DAY),
        courseBreak(holidays, ceramics, "2027-01-02", null));

    SyncRequests.push(
            boris,
            SyncRequests.upsert(BREAK, holidays, "{\"lastDay\":\"2027-01-10\"}"),
            SyncRequests.delete(BREAK, holidays),
            courseBreak(other, ceramics, "2027-01-02", null))
        .andExpect(jsonPath("$.results.length()").value(3))
        .andExpect(jsonPath("$.results[*].code", everyItem(is("lessons.not_found"))));

    assertThat(SyncRequests.change(boris, 0, BREAK, holidays)).isNull();
    assertThat(SyncRequests.fields(anna, BREAK, holidays)).containsEntry("lastDay", null);
  }

  @Test
  void deletingTheCourseOrItsChildDeletesItsBreaks() throws Exception {
    UUID chess = UUID.randomUUID();
    pushApplied(
        anna,
        courseBreak(holidays, swimming, "2027-01-02", null),
        courseOf("childId", masha, chess, "Шахматы", FIRST_DAY),
        courseBreak(other, chess, "2027-01-02", null));

    pushApplied(anna, SyncRequests.delete(COURSE, swimming));
    assertThat(SyncRequests.fields(boris, BREAK, holidays)).isNull();
    assertThat(SyncRequests.fields(boris, BREAK, other)).isNotNull();

    pushApplied(anna, SyncRequests.delete("child", masha));
    assertThat(SyncRequests.fields(boris, BREAK, other)).isNull();
  }
}
