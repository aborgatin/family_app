package io.github.aborgatin.familyapp.lessons;

import static io.github.aborgatin.familyapp.LessonOperations.COURSE;
import static io.github.aborgatin.familyapp.LessonOperations.SCHEDULE;
import static io.github.aborgatin.familyapp.LessonOperations.courseOf;
import static io.github.aborgatin.familyapp.LessonOperations.courseWith;
import static io.github.aborgatin.familyapp.LessonOperations.deleteScheduleOn;
import static io.github.aborgatin.familyapp.LessonOperations.schedule;
import static io.github.aborgatin.familyapp.LessonOperations.scheduleChangedOn;
import static io.github.aborgatin.familyapp.SyncRequests.pushApplied;
import static org.assertj.core.api.Assertions.assertThat;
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
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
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
 * Courses and their schedules through the sync push and pull (spec #330, ticket #332): the {@code
 * course} and {@code course_schedule} tables. Two {@code Browser}s play Anna's phone and Boris's
 * phone; every test starts on Friday, 25 December 2026, with the Child Маша.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import({PostgresTestcontainer.class, TestClock.Config.class})
class CoursesSyncTest {

  static final String TODAY = "2026-12-25";

  /** The first day of a Course that has had Lessons. */
  static final String WEEKS_AGO = "2026-12-01";

  @Autowired MockMvc mvc;
  @Autowired JdbcTemplate jdbc;
  @Autowired TestClock clock;

  Browser anna;
  Browser boris;
  String annaId;
  final UUID masha = UUID.randomUUID();
  final UUID swimming = UUID.randomUUID();

  @BeforeEach
  void annaAndBorisHaveMasha() throws Exception {
    clock.setToday(LocalDate.parse(TODAY));
    FreshInstallation.reset(jdbc);
    anna = SyncRequests.bootstrapAnna(mvc);
    boris = SyncRequests.loginBoris(mvc, jdbc);
    annaId = SyncRequests.memberId(anna);
    pushApplied(
        anna, SyncRequests.upsert("child", masha, "{\"name\":\"Маша\",\"color\":\"coral\"}"));
  }

  /** The id every device gives the schedule version of the Course from this day. */
  private static UUID versionId(UUID course, String day) {
    return NameBasedId.of(course, day);
  }

  @Test
  void aChildsCourseReachesBothMembersWithItsSchedule() throws Exception {
    UUID version = versionId(swimming, TODAY);

    pushApplied(
        anna,
        courseWith(
            "childId",
            masha,
            swimming,
            " Плавание ",
            TODAY,
            ",\"packageSum\":120.5,\"packageCurrency\":\"RUB\",\"alreadyPaid\":-2,"
                + "\"dueAt\":\"LAST_PAID\""),
        schedule(version, swimming, TODAY, 5, 2));

    for (Browser member : new Browser[] {anna, boris}) {
      assertThat(SyncRequests.fields(member, COURSE, swimming))
          .containsEntry("childId", masha.toString())
          .containsEntry("memberId", null)
          .containsEntry("name", "Плавание")
          .containsEntry("icon", "study")
          .containsEntry("iconColor", "blue")
          .containsEntry("packageLessons", 8)
          .containsEntry("packageSum", 120.5)
          .containsEntry("packageCurrency", "RUB")
          .containsEntry("alreadyPaid", -2)
          .containsEntry("firstDay", TODAY)
          .containsEntry("dueAt", "LAST_PAID")
          .containsEntry("finishedDay", null);
      assertThat(SyncRequests.fields(member, SCHEDULE, version))
          .containsEntry("courseId", swimming.toString())
          .containsEntry("appliesFrom", TODAY)
          .containsEntry("weekdays", List.of(2, 5));
    }
  }

  @Test
  void whatACourseLeavesOutTakesItsDefault() throws Exception {
    pushApplied(anna, courseOf("childId", masha, swimming, "Плавание", TODAY));

    assertThat(SyncRequests.fields(anna, COURSE, swimming))
        .containsEntry("packageSum", null)
        .containsEntry("packageCurrency", "EUR")
        .containsEntry("alreadyPaid", 0)
        .containsEntry("dueAt", "FIRST_UNPAID");
  }

  @Test
  void aMembersOwnCourseNeverReachesTheOtherMember() throws Exception {
    long before = SyncRequests.version(SyncRequests.pull(boris, 0));
    UUID version = versionId(swimming, TODAY);

    pushApplied(
        anna,
        courseOf("memberId", annaId, swimming, "Керамика", TODAY),
        schedule(version, swimming, TODAY));

    assertThat(SyncRequests.fields(anna, COURSE, swimming)).containsEntry("memberId", annaId);
    assertThat(SyncRequests.fields(anna, SCHEDULE, version)).containsEntry("weekdays", List.of());
    for (long since : new long[] {before, 0}) {
      assertThat(SyncRequests.change(boris, since, COURSE, swimming)).isNull();
      assertThat(SyncRequests.change(boris, since, SCHEDULE, version)).isNull();
    }
  }

  @Test
  void theOtherMembersPushToAMembersOwnCourseIsRefused() throws Exception {
    UUID version = versionId(swimming, TODAY);
    UUID later = versionId(swimming, "2026-12-28");
    UUID forAnna = UUID.randomUUID();
    pushApplied(
        anna,
        courseOf("memberId", annaId, swimming, "Керамика", TODAY),
        schedule(version, swimming, TODAY, 1));

    SyncRequests.push(
            boris,
            SyncRequests.upsert(COURSE, swimming, "{\"name\":\"Моё\"}"),
            SyncRequests.delete(COURSE, swimming),
            schedule(version, swimming, TODAY, 3),
            SyncRequests.delete(SCHEDULE, version),
            schedule(later, swimming, "2026-12-28", 3),
            courseOf("memberId", annaId, forAnna, "Для Анны", TODAY))
        .andExpect(jsonPath("$.results.length()").value(6))
        .andExpect(jsonPath("$.results[*].status", everyItem(is("rejected"))))
        .andExpect(jsonPath("$.results[*].code", everyItem(is("lessons.not_found"))));

    assertThat(SyncRequests.fields(anna, COURSE, swimming)).containsEntry("name", "Керамика");
    assertThat(SyncRequests.fields(anna, SCHEDULE, version)).containsEntry("weekdays", List.of(1));
    assertThat(SyncRequests.fields(anna, SCHEDULE, later)).isNull();
    assertThat(SyncRequests.fields(anna, COURSE, forAnna)).isNull();
  }

  @Test
  void aCourseNeedsExactlyOnePersonANameAnIconAPackageAndAFirstDay() throws Exception {
    SyncRequests.push(
            anna,
            SyncRequests.upsert(COURSE, UUID.randomUUID(), "{\"name\":\"  \"}"),
            courseWith(
                "childId",
                masha,
                UUID.randomUUID(),
                "Плавание",
                TODAY,
                ",\"memberId\":\"%s\"".formatted(annaId)),
            courseOf("childId", UUID.randomUUID(), UUID.randomUUID(), "Плавание", TODAY))
        .andExpect(
            jsonPath(
                "$.results[*].code",
                contains("validation.failed", "validation.failed", "child.not_found")))
        .andExpect(
            jsonPath(
                "$.results[0].params.errors[*].field",
                contains("memberId", "name", "icon", "iconColor", "packageLessons", "firstDay")))
        .andExpect(jsonPath("$.results[0].params.errors[*].code", everyItem(is("required"))))
        .andExpect(jsonPath("$.results[1].params.errors[0].field").value("childId"));
    assertThat(SyncRequests.changes(anna, COURSE)).isEmpty();
  }

  @ParameterizedTest
  @CsvSource(
      delimiter = '|',
      value = {
        "packageLessons  | 0",
        "packageLessons  | 101",
        "packageLessons  | 1.5",
        "packageLessons  | null",
        "alreadyPaid     | -101",
        "alreadyPaid     | 101",
        "alreadyPaid     | 0.5",
        "alreadyPaid     | null",
        "packageSum      | 0",
        "packageSum      | -1",
        "packageSum      | 1000000.01",
        "packageSum      | 10.005",
        "packageCurrency | \"USD\"",
        "packageCurrency | null",
        "dueAt           | \"NEVER\"",
        "dueAt           | null",
        "firstDay        | \"2026-12-27\"",
        "firstDay        | \"вчера\"",
      })
  void aValuePastItsLimitIsRejected(String field, String value) throws Exception {
    SyncRequests.push(anna, courseCarrying(field, value))
        .andExpect(jsonPath("$.results[0].status").value("rejected"))
        .andExpect(jsonPath("$.results[0].code").value("validation.failed"))
        .andExpect(jsonPath("$.results[0].params.errors[*].field", contains(field)));

    assertThat(SyncRequests.changes(anna, COURSE)).isEmpty();
  }

  @ParameterizedTest
  @CsvSource(
      delimiter = '|',
      value = {
        "packageLessons | 1",
        "packageLessons | 100",
        "alreadyPaid    | -100",
        "alreadyPaid    | 100",
        "packageSum     | 0.01",
        "packageSum     | 1000000",
        "packageSum     | 1234.56",
        "packageSum     | null",
        // The day of a phone east of the server, and of one that was offline for weeks.
        "firstDay       | \"2026-12-26\"",
        "firstDay       | \"2026-11-01\"",
      })
  void aValueAtItsLimitIsKept(String field, String value) throws Exception {
    pushApplied(anna, courseCarrying(field, value));

    assertThat(SyncRequests.changes(anna, COURSE)).hasSize(1);
  }

  /** Маша's Course whose {@code field} carries {@code value} (JSON). */
  private String courseCarrying(String field, String value) {
    Map<String, String> fields =
        new LinkedHashMap<>(
            Map.of(
                "childId", "\"" + masha + "\"",
                "name", "\"Плавание\"",
                "icon", "\"study\"",
                "iconColor", "\"blue\"",
                "packageLessons", "8",
                "firstDay", "\"" + TODAY + "\""));
    fields.put(field, value);
    return SyncRequests.upsert(
        COURSE,
        swimming,
        fields.entrySet().stream()
            .map(entry -> "\"" + entry.getKey() + "\":" + entry.getValue())
            .collect(Collectors.joining(",", "{", "}")));
  }

  @Test
  void anUnknownIconOrColourIsRejected() throws Exception {
    SyncRequests.push(
            anna, courseCarrying("icon", "\"unicorn\""), courseCarrying("iconColor", "\"mauve\""))
        .andExpect(
            jsonPath(
                "$.results[*].code", contains("course.icon_invalid", "course.icon_color_invalid")));
  }

  @Test
  void aChangeSetsOnlyTheFieldsItCarries() throws Exception {
    pushApplied(
        anna,
        courseWith("childId", masha, swimming, "Плавание", TODAY, ",\"packageSum\":120"),
        SyncRequests.upsert(COURSE, swimming, "{\"packageLessons\":10}"));
    pushApplied(boris, SyncRequests.upsert(COURSE, swimming, "{\"name\":\"Бассейн\"}"));

    assertThat(SyncRequests.fields(anna, COURSE, swimming))
        .containsEntry("name", "Бассейн")
        .containsEntry("packageLessons", 10)
        .containsEntry("packageSum", 120.0);
  }

  @Test
  void thePersonAndTheFirstDayNeverChange() throws Exception {
    UUID petya = UUID.randomUUID();
    pushApplied(
        anna,
        SyncRequests.upsert("child", petya, "{\"name\":\"Петя\",\"color\":\"blue\"}"),
        courseOf("childId", masha, swimming, "Плавание", TODAY));

    SyncRequests.push(
            anna,
            SyncRequests.upsert(COURSE, swimming, "{\"childId\":\"%s\"}".formatted(petya)),
            SyncRequests.upsert(COURSE, swimming, "{\"childId\":null}"),
            SyncRequests.upsert(
                COURSE, swimming, "{\"childId\":null,\"memberId\":\"%s\"}".formatted(annaId)),
            SyncRequests.upsert(COURSE, swimming, "{\"memberId\":\"%s\"}".formatted(annaId)),
            SyncRequests.upsert(COURSE, swimming, "{\"firstDay\":\"2026-12-24\"}"),
            // The same person again changes nothing: a push repeated after a lost answer.
            courseOf("childId", masha, swimming, "Плавание", TODAY))
        .andExpect(
            jsonPath(
                "$.results[*].status",
                contains("rejected", "rejected", "rejected", "rejected", "rejected", "applied")));

    assertThat(SyncRequests.fields(boris, COURSE, swimming))
        .containsEntry("childId", masha.toString())
        .containsEntry("memberId", null)
        .containsEntry("firstDay", TODAY);
  }

  @Test
  void aCourseIsFinishedAndResumed() throws Exception {
    pushApplied(anna, courseOf("childId", masha, swimming, "Плавание", WEEKS_AGO));

    pushApplied(
        boris, SyncRequests.upsert(COURSE, swimming, "{\"finishedDay\":\"%s\"}".formatted(TODAY)));
    assertThat(SyncRequests.fields(anna, COURSE, swimming))
        .containsEntry("finishedDay", TODAY)
        .containsEntry("resumedDay", null);
    // Another change leaves it finished.
    pushApplied(anna, SyncRequests.upsert(COURSE, swimming, "{\"name\":\"Бассейн\"}"));
    assertThat(SyncRequests.fields(boris, COURSE, swimming)).containsEntry("finishedDay", TODAY);

    pushApplied(
        anna,
        SyncRequests.upsert(
            COURSE, swimming, "{\"finishedDay\":null,\"resumedDay\":\"%s\"}".formatted(TODAY)));
    assertThat(SyncRequests.fields(boris, COURSE, swimming))
        .containsEntry("finishedDay", null)
        .containsEntry("resumedDay", TODAY)
        .containsEntry("name", "Бассейн");
  }

  @ParameterizedTest
  @ValueSource(strings = {"finishedDay", "resumedDay"})
  void aCourseIsFinishedAndResumedFromItsFirstDayToToday(String field) throws Exception {
    pushApplied(anna, courseOf("childId", masha, swimming, "Плавание", WEEKS_AGO));
    LocalDate today = LocalDate.parse(TODAY);
    // A day more is another device's calendar.
    for (Object day : new Object[] {WEEKS_AGO, today.plusDays(1)}) {
      pushApplied(
          anna, SyncRequests.upsert(COURSE, swimming, "{\"%s\":\"%s\"}".formatted(field, day)));
    }

    for (Object day :
        new Object[] {LocalDate.parse(WEEKS_AGO).minusDays(1), today.plusDays(2), "вчера"}) {
      SyncRequests.push(
              anna, SyncRequests.upsert(COURSE, swimming, "{\"%s\":\"%s\"}".formatted(field, day)))
          .andExpect(jsonPath("$.results[0].code").value("validation.failed"))
          .andExpect(jsonPath("$.results[0].params.errors[*].field", contains(field)));
    }
  }

  @Test
  void twoDevicesWritingTheSameDaysScheduleMakeOneVersion() throws Exception {
    UUID version = versionId(swimming, TODAY);
    pushApplied(
        anna,
        courseOf("childId", masha, swimming, "Плавание", TODAY),
        schedule(version, swimming, TODAY, 2));

    pushApplied(boris, schedule(version, swimming, TODAY, 4, 4, 1));

    assertThat(SyncRequests.changes(anna, SCHEDULE)).hasSize(1);
    assertThat(SyncRequests.fields(anna, SCHEDULE, version))
        .containsEntry("weekdays", List.of(1, 4));
  }

  @Test
  void aScheduleVersionUnderAnotherIdOrMovedToAnotherDayIsRejected() throws Exception {
    UUID version = versionId(swimming, TODAY);
    UUID chess = UUID.randomUUID();
    pushApplied(
        anna,
        courseOf("childId", masha, swimming, "Плавание", TODAY),
        courseOf("childId", masha, chess, "Шахматы", TODAY),
        schedule(version, swimming, TODAY, 2));

    SyncRequests.push(
            anna,
            schedule(UUID.randomUUID(), swimming, TODAY, 3),
            schedule(version, swimming, "2026-12-28", 3),
            schedule(version, chess, TODAY, 3))
        .andExpect(jsonPath("$.results.length()").value(3))
        .andExpect(jsonPath("$.results[*].code", everyItem(is("validation.failed"))));

    assertThat(SyncRequests.changes(anna, SCHEDULE)).hasSize(1);
    assertThat(SyncRequests.fields(anna, SCHEDULE, version)).containsEntry("weekdays", List.of(2));
  }

  @ParameterizedTest
  @ValueSource(strings = {"[0]", "[8]", "[1.5]", "[\"1\"]", "\"1\"", "null", "[null]"})
  void weekdaysThatAreNoneAreRejected(String weekdays) throws Exception {
    pushApplied(anna, courseOf("childId", masha, swimming, "Плавание", TODAY));

    SyncRequests.push(
            anna,
            SyncRequests.upsert(
                SCHEDULE,
                versionId(swimming, TODAY),
                "{\"courseId\":\"%s\",\"appliesFrom\":\"%s\",\"weekdays\":%s}"
                    .formatted(swimming, TODAY, weekdays)))
        .andExpect(jsonPath("$.results[0].code").value("validation.failed"))
        .andExpect(jsonPath("$.results[0].params.errors[*].field", contains("weekdays")));
  }

  @Test
  void aScheduleAppliesFromTheFirstDayToAYearAhead() throws Exception {
    pushApplied(anna, courseOf("childId", masha, swimming, "Плавание", TODAY));

    // A day more than a year is another device's today.
    SyncRequests.push(
            anna,
            schedule(versionId(swimming, "2026-12-24"), swimming, "2026-12-24", 1),
            schedule(versionId(swimming, "2027-12-27"), swimming, "2027-12-27", 1),
            schedule(versionId(swimming, "2027-12-26"), swimming, "2027-12-26", 1),
            schedule(versionId(swimming, TODAY), swimming, TODAY, 1))
        .andExpect(
            jsonPath(
                "$.results[*].status", contains("rejected", "rejected", "applied", "applied")));
  }

  @Test
  void aScheduleChangeNeverAppliesFromAnEarlierDay() throws Exception {
    String firstDay = "2026-12-01";
    UUID first = versionId(swimming, firstDay);
    pushApplied(
        anna,
        courseOf("childId", masha, swimming, "Плавание", firstDay),
        scheduleChangedOn(firstDay, first, swimming, firstDay, 2));

    SyncRequests.push(
            anna,
            schedule(versionId(swimming, "2026-12-23"), swimming, "2026-12-23", 4),
            SyncRequests.upsert(SCHEDULE, first, "{\"weekdays\":[4]}"),
            // Yesterday is still today on a device west of the server.
            schedule(versionId(swimming, "2026-12-24"), swimming, "2026-12-24", 4))
        .andExpect(jsonPath("$.results[*].status", contains("rejected", "rejected", "applied")))
        .andExpect(jsonPath("$.results[0].code").value("validation.failed"))
        .andExpect(jsonPath("$.results[0].params.errors[*].field", contains("appliesFrom")))
        .andExpect(jsonPath("$.results[1].params.errors[*].field", contains("appliesFrom")));

    assertThat(SyncRequests.fields(boris, SCHEDULE, first)).containsEntry("weekdays", List.of(2));
  }

  @Test
  void aScheduleChangedOfflineAppliesFromTheDayItWasMadeOnHoweverLateItArrives() throws Exception {
    String firstDay = "2026-12-01";
    UUID version = versionId(swimming, "2026-12-10");
    pushApplied(
        anna,
        courseOf("childId", masha, swimming, "Плавание", firstDay),
        scheduleChangedOn(firstDay, versionId(swimming, firstDay), swimming, firstDay, 2));

    SyncRequests.push(
            anna,
            scheduleChangedOn("2026-12-10", version, swimming, "2026-12-10", 4),
            scheduleChangedOn(
                "2026-12-10", versionId(swimming, "2026-12-09"), swimming, "2026-12-09", 5),
            scheduleChangedOn("вчера", version, swimming, "2026-12-10", 5))
        .andExpect(jsonPath("$.results[*].status", contains("applied", "rejected", "rejected")))
        .andExpect(jsonPath("$.results[1].params.errors[*].field", contains("appliesFrom")))
        .andExpect(jsonPath("$.results[2].params.errors[*].field", contains("changedOn")));

    assertThat(SyncRequests.fields(boris, SCHEDULE, version))
        .containsEntry("weekdays", List.of(4))
        .doesNotContainKey("changedOn");
  }

  /** Resuming a finished Course takes back what the other Member's device wrote unaware of it. */
  @Test
  void aScheduleFromAfterTheLastDayGoesAsOfThatDayEvenOnceItApplied() throws Exception {
    UUID late = versionId(swimming, "2026-12-21");
    UUID dayAfter = versionId(swimming, "2026-12-19");
    pushApplied(
        anna,
        courseOf("childId", masha, swimming, "Плавание", WEEKS_AGO),
        SyncRequests.upsert(COURSE, swimming, "{\"finishedDay\":\"2026-12-18\"}"));
    pushApplied(
        boris,
        scheduleChangedOn("2026-12-19", dayAfter, swimming, "2026-12-19", 4),
        scheduleChangedOn("2026-12-19", late, swimming, "2026-12-21", 1));

    pushApplied(
        anna,
        deleteScheduleOn("2026-12-18", late),
        SyncRequests.upsert(SCHEDULE, dayAfter, "{\"weekdays\":[],\"changedOn\":\"2026-12-18\"}"));

    assertThat(SyncRequests.fields(boris, SCHEDULE, late)).isNull();
    assertThat(SyncRequests.fields(boris, SCHEDULE, dayAfter)).containsEntry("weekdays", List.of());
  }

  @Test
  void onlyAScheduleVersionStillToComeIsDeleted() throws Exception {
    String firstDay = "2026-12-01";
    UUID first = versionId(swimming, firstDay);
    UUID past = versionId(swimming, "2026-12-15");
    UUID today = versionId(swimming, TODAY);
    UUID tomorrow = versionId(swimming, "2026-12-26");
    UUID later = versionId(swimming, "2027-01-11");
    pushApplied(
        anna,
        courseOf("childId", masha, swimming, "Плавание", firstDay),
        scheduleChangedOn(firstDay, first, swimming, firstDay, 1),
        scheduleChangedOn(firstDay, past, swimming, "2026-12-15", 2),
        schedule(today, swimming, TODAY, 3),
        schedule(tomorrow, swimming, "2026-12-26", 4),
        schedule(later, swimming, "2027-01-11", 5));

    SyncRequests.push(
            boris,
            SyncRequests.delete(SCHEDULE, first),
            SyncRequests.delete(SCHEDULE, past),
            deleteScheduleOn(TODAY, today),
            deleteScheduleOn(TODAY, tomorrow),
            SyncRequests.delete(SCHEDULE, later))
        .andExpect(
            jsonPath(
                "$.results[*].status",
                contains("rejected", "rejected", "rejected", "applied", "applied")))
        .andExpect(jsonPath("$.results[2].code").value("validation.failed"))
        .andExpect(jsonPath("$.results[2].params.errors[*].field", contains("appliesFrom")));

    assertThat(SyncRequests.fields(anna, SCHEDULE, first)).isNotNull();
    assertThat(SyncRequests.fields(anna, SCHEDULE, past)).isNotNull();
    assertThat(SyncRequests.fields(anna, SCHEDULE, today)).isNotNull();
    assertThat(SyncRequests.fields(anna, SCHEDULE, tomorrow)).isNull();
    assertThat(SyncRequests.fields(anna, SCHEDULE, later)).isNull();
  }

  @Test
  void aVersionDeletedOfflineBeforeItAppliedIsDeletedHoweverLateItArrives() throws Exception {
    String firstDay = "2026-12-01";
    UUID version = versionId(swimming, "2026-12-20");
    pushApplied(
        anna,
        courseOf("childId", masha, swimming, "Плавание", firstDay),
        scheduleChangedOn(firstDay, version, swimming, "2026-12-20", 4));

    pushApplied(anna, deleteScheduleOn("2026-12-19", version));

    assertThat(SyncRequests.fields(boris, SCHEDULE, version)).isNull();
  }

  @Test
  void aCoursesFirstScheduleIsNeverDeletedWhateverDayTheDeviceSays() throws Exception {
    UUID version = versionId(swimming, TODAY);
    pushApplied(
        anna,
        courseOf("childId", masha, swimming, "Плавание", TODAY),
        schedule(version, swimming, TODAY, 1));

    SyncRequests.push(
            anna,
            deleteScheduleOn("2020-01-01", version),
            // Without a day, yesterday is still today: the Course wasn't there yet.
            SyncRequests.delete(SCHEDULE, version))
        .andExpect(jsonPath("$.results[*].status", contains("rejected", "rejected")))
        .andExpect(jsonPath("$.results[0].params.errors[*].field", contains("appliesFrom")));

    assertThat(SyncRequests.fields(boris, SCHEDULE, version)).containsEntry("weekdays", List.of(1));
  }

  @Test
  void aDeletedScheduleVersionComesBackWhenWrittenAgain() throws Exception {
    UUID version = versionId(swimming, "2027-01-11");
    pushApplied(
        anna,
        courseOf("childId", masha, swimming, "Плавание", TODAY),
        schedule(version, swimming, "2027-01-11", 2),
        SyncRequests.delete(SCHEDULE, version));
    assertThat(SyncRequests.fields(boris, SCHEDULE, version)).isNull();

    pushApplied(boris, schedule(version, swimming, "2027-01-11", 3));

    assertThat(SyncRequests.fields(anna, SCHEDULE, version)).containsEntry("weekdays", List.of(3));
  }

  @Test
  void deletingACourseDeletesItsScheduleForGood() throws Exception {
    UUID version = versionId(swimming, TODAY);
    UUID chess = UUID.randomUUID();
    pushApplied(
        anna,
        courseOf("childId", masha, swimming, "Плавание", TODAY),
        schedule(version, swimming, TODAY, 2),
        courseOf("childId", masha, chess, "Шахматы", TODAY),
        schedule(versionId(chess, TODAY), chess, TODAY, 3));
    long before = SyncRequests.version(SyncRequests.pull(boris, 0));

    pushApplied(anna, SyncRequests.delete(COURSE, swimming));

    assertThat(SyncRequests.change(boris, before, COURSE, swimming)).containsEntry("deleted", true);
    assertThat(SyncRequests.change(boris, before, SCHEDULE, version))
        .containsEntry("deleted", true);
    assertThat(SyncRequests.fields(boris, SCHEDULE, versionId(chess, TODAY))).isNotNull();
    SyncRequests.push(
            boris,
            schedule(version, swimming, TODAY, 5),
            schedule(versionId(swimming, "2026-12-28"), swimming, "2026-12-28", 5),
            SyncRequests.upsert(COURSE, swimming, "{\"name\":\"Бассейн\"}"))
        .andExpect(jsonPath("$.results[*].status", contains("ignored", "ignored", "ignored")));
    assertThat(SyncRequests.fields(anna, SCHEDULE, version)).isNull();
  }

  @Test
  void deletingAChildDeletesTheirCourses() throws Exception {
    UUID version = versionId(swimming, TODAY);
    UUID ceramics = UUID.randomUUID();
    pushApplied(
        anna,
        courseOf("childId", masha, swimming, "Плавание", TODAY),
        schedule(version, swimming, TODAY, 2),
        courseOf("memberId", annaId, ceramics, "Керамика", TODAY));

    pushApplied(boris, SyncRequests.delete("child", masha));

    assertThat(SyncRequests.fields(anna, COURSE, swimming)).isNull();
    assertThat(SyncRequests.fields(anna, SCHEDULE, version)).isNull();
    assertThat(SyncRequests.fields(anna, COURSE, ceramics)).isNotNull();
  }

  @Test
  void aCourseMadeOfflineForAChildDeletedMeanwhileIsIgnoredWithItsSchedule() throws Exception {
    pushApplied(boris, SyncRequests.delete("child", masha));

    SyncRequests.push(
            anna,
            courseOf("childId", masha, swimming, "Плавание", TODAY),
            schedule(versionId(swimming, TODAY), swimming, TODAY, 2))
        .andExpect(jsonPath("$.results[*].status", contains("ignored", "ignored")));

    assertThat(SyncRequests.changes(anna, COURSE)).isEmpty();
  }

  @Test
  void aScheduleOfNoCourseIsRefused() throws Exception {
    SyncRequests.push(anna, schedule(versionId(swimming, TODAY), swimming, TODAY, 2))
        .andExpect(jsonPath("$.results[0].code").value("lessons.not_found"))
        .andExpect(jsonPath("$.results[0].params.courseId").value(swimming.toString()));
  }
}
