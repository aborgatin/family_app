package io.github.aborgatin.familyapp.notifications;

import static io.github.aborgatin.familyapp.LessonOperations.addedLesson;
import static io.github.aborgatin.familyapp.LessonOperations.cancelledLesson;
import static io.github.aborgatin.familyapp.LessonOperations.courseBreak;
import static io.github.aborgatin.familyapp.LessonOperations.courseWith;
import static io.github.aborgatin.familyapp.LessonOperations.movedLesson;
import static io.github.aborgatin.familyapp.LessonOperations.payment;
import static io.github.aborgatin.familyapp.LessonOperations.schedule;
import static io.github.aborgatin.familyapp.SyncRequests.pushApplied;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import io.github.aborgatin.familyapp.Browser;
import io.github.aborgatin.familyapp.FakePushGateway;
import io.github.aborgatin.familyapp.FreshInstallation;
import io.github.aborgatin.familyapp.InstallationZone;
import io.github.aborgatin.familyapp.PostgresTestcontainer;
import io.github.aborgatin.familyapp.PushDevices;
import io.github.aborgatin.familyapp.SyncRequests;
import io.github.aborgatin.familyapp.TestClock;
import io.github.aborgatin.familyapp.sync.NameBasedId;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

/**
 * The Reminder of a Course due a Payment (spec #330 "Reminder", ticket #339): at {@code
 * REMINDER_MORNING_TIME} (09:00 here) of a day with a Lesson, in the installation's time zone.
 * Every test starts at 07:00 on Friday, 25 December 2026, with the Course «Плавание» of the Child
 * Маша on Fridays, nothing paid yet: its first Lesson is that day.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import({PostgresTestcontainer.class, TestClock.Config.class, FakePushGateway.Config.class})
class CourseReminderTest {

  static final String ANNA_PHONE = "https://web.push.apple.com/anna-phone";
  static final String BORIS_PHONE = "https://web.push.apple.com/boris-phone";

  static final LocalDate FRIDAY = LocalDate.of(2026, 12, 25);
  static final int FRIDAYS = 5;
  static final ZoneId MADRID = ZoneId.of("Europe/Madrid");

  @Autowired MockMvc mvc;
  @Autowired JdbcTemplate jdbc;
  @Autowired FakePushGateway gateway;
  @Autowired TestClock clock;
  @Autowired SchedulerStep step;

  Browser anna;
  Browser boris;
  final UUID masha = UUID.randomUUID();
  final UUID swimming = UUID.randomUUID();
  final UUID ceramics = UUID.randomUUID();
  final UUID chess = UUID.randomUUID();

  @BeforeEach
  void mashaSwimsOnFridaysNothingPaid() throws Exception {
    FreshInstallation.reset(jdbc);
    gateway.reset();
    clock.set(clock.at(FRIDAY, "07:00"));
    anna = SyncRequests.bootstrapAnna(mvc);
    boris = SyncRequests.loginBoris(mvc, jdbc);
    for (Browser device : new Browser[] {anna, boris}) {
      PushDevices.switchNotifications(device, true);
    }
    PushDevices.subscribe(anna, ANNA_PHONE).andExpect(status().isNoContent());
    PushDevices.subscribe(boris, BORIS_PHONE).andExpect(status().isNoContent());
    pushApplied(
        anna, SyncRequests.upsert("child", masha, "{\"name\":\"Маша\",\"color\":\"coral\"}"));
    course("childId", masha, swimming, "Плавание", ",\"packageSum\":120");
    step.run(); // the previous step, at 07:00
  }

  @Test
  void bothMembersAreRemindedOfAChildsCourseAtTheMorningTimeOfTheLessonsDay() throws Exception {
    clock.everyMinuteUntil(clock.at(FRIDAY, "08:59"), step::run);
    assertThat(reminders()).isEmpty();

    clock.everyMinuteUntil(clock.at(FRIDAY, "12:00"), step::run);

    assertThat(phones()).containsExactlyInAnyOrder(ANNA_PHONE, BORIS_PHONE);
    for (FakePushGateway.Push sent : reminders()) {
      assertThat(sent.payloadJson())
          .isEqualTo(
              FakePushGateway.json(
                  """
              {"type":"courseReminder","courseName":"Плавание","childName":"Маша",\
              "day":"2026-12-25","left":0,"packageLessons":8,"packageSum":120.00,\
              "packageCurrency":"EUR","url":"/lessons/%s"}"""
                      .formatted(swimming)));
      assertThat(sent.ttl()).isEqualTo(Duration.ofHours(24));
      assertThat(sent.urgency()).isEqualTo(Urgency.HIGH);
    }
  }

  @Test
  void aMembersOwnCourseRemindsThatMemberAlone() throws Exception {
    pushApplied(anna, SyncRequests.delete("course", swimming));
    course("memberId", SyncRequests.memberId(anna), ceramics, "Керамика", "");

    stepAt(clock.at(FRIDAY, "09:00"));

    assertThat(phones()).containsExactly(ANNA_PHONE);
    JsonNode payload = reminders().get(0).payloadJson();
    assertThat(payload.get("courseName").asText()).isEqualTo("Керамика");
    assertThat(payload.get("childName").isNull()).isTrue();
    assertThat(payload.get("packageSum").isNull()).isTrue();
  }

  @Test
  void aMemberWithTheNotificationsSwitchOffIsNotReminded() throws Exception {
    PushDevices.switchNotifications(boris, false);

    stepAt(clock.at(FRIDAY, "09:00"));

    assertThat(phones()).containsExactly(ANNA_PHONE);
  }

  @Test
  void eachCourseHasAPushOfItsOwnHoweverManyLessonsItHasThatDay() throws Exception {
    course("childId", masha, chess, "Шахматы", "");
    pushApplied(anna, addedLesson(UUID.randomUUID(), swimming, FRIDAY.toString()));

    stepAt(clock.at(FRIDAY, "09:00"));

    assertThat(reminders())
        .filteredOn(sent -> sent.endpoint().equals(ANNA_PHONE))
        .extracting(sent -> sent.payloadJson().get("courseName").asText())
        .containsExactly("Плавание", "Шахматы");
  }

  @Test
  void unpaidItIsRemindedOfAgainOnTheNextLessonsDayAndNotInBetween() throws Exception {
    assertThat(daysReminded(FRIDAY, FRIDAY.plusDays(14)))
        .containsExactly("2026-12-25", "2027-01-01", "2027-01-08");
    assertThat(reminders())
        .filteredOn(sent -> sent.endpoint().equals(ANNA_PHONE))
        .extracting(sent -> sent.payloadJson().get("left").asInt())
        .containsExactly(0, -1, -2);
  }

  @Test
  void aPaymentRecordedEarlierSendsNoneUntilItsLessonsAreUsedUp() throws Exception {
    pushApplied(anna, payment(UUID.randomUUID(), swimming, 2, FRIDAY.toString()));

    assertThat(daysReminded(FRIDAY, FRIDAY.plusDays(14))).containsExactly("2027-01-08");
  }

  @Test
  void aCourseDueAtItsLastPaidLessonIsRemindedOfOneLessonEarlier() throws Exception {
    pushApplied(anna, SyncRequests.delete("course", swimming));
    course("childId", masha, chess, "Шахматы", ",\"dueAt\":\"LAST_PAID\",\"alreadyPaid\":2");

    assertThat(daysReminded(FRIDAY, FRIDAY.plusDays(14)))
        .containsExactly("2027-01-01", "2027-01-08");
    assertThat(reminders())
        .filteredOn(sent -> sent.endpoint().equals(ANNA_PHONE))
        .extracting(sent -> sent.payloadJson().get("left").asInt())
        .containsExactly(1, 0);
  }

  @Test
  void aCancelledLessonsDaySendsNoneThoughAnEarlierOneIsUnpaid() throws Exception {
    // On 1 January the Course is still due, since the unpaid Lesson of 25 December.
    pushApplied(anna, cancelledLesson(swimming, "2027-01-01", false));

    assertThat(daysReminded(FRIDAY, FRIDAY.plusDays(14)))
        .containsExactly("2026-12-25", "2027-01-08");
  }

  @Test
  void aMovedLessonIsRemindedOfOnItsNewDay() throws Exception {
    pushApplied(anna, movedLesson(swimming, "2026-12-25", "2026-12-28"));

    assertThat(daysReminded(FRIDAY, FRIDAY.plusDays(6))).containsExactly("2026-12-28");
  }

  @Test
  void aBreakSendsNoneNotEvenForALessonAddedInIt() throws Exception {
    pushApplied(
        anna,
        courseBreak(UUID.randomUUID(), swimming, "2026-12-25", "2027-01-07"),
        addedLesson(UUID.randomUUID(), swimming, "2026-12-29"));

    assertThat(daysReminded(FRIDAY, FRIDAY.plusDays(14))).containsExactly("2027-01-08");
  }

  @Test
  void aFinishedCourseSendsNone() throws Exception {
    pushApplied(anna, SyncRequests.upsert("course", swimming, "{\"finishedDay\":\"2026-12-25\"}"));

    assertThat(daysReminded(FRIDAY, FRIDAY.plusDays(7))).isEmpty();
  }

  @Test
  void aResumedCourseIsRemindedOfFromItsNextLessonOn() throws Exception {
    LocalDate resumed = LocalDate.of(2027, 1, 4);
    assertThat(daysReminded(FRIDAY, FRIDAY)).containsExactly("2026-12-25");
    pushApplied(
        anna,
        SyncRequests.upsert("course", swimming, "{\"finishedDay\":\"2026-12-25\"}"),
        schedule(NameBasedId.of(swimming, "2026-12-26"), swimming, "2026-12-26"));
    daysReminded(FRIDAY.plusDays(1), resumed);

    // The Lesson of 25 December is still unpaid.
    pushApplied(
        anna,
        SyncRequests.upsert(
            "course", swimming, "{\"finishedDay\":null,\"resumedDay\":\"2027-01-04\"}"),
        schedule(NameBasedId.of(swimming, "2027-01-04"), swimming, "2027-01-04", FRIDAYS));

    assertThat(daysReminded(resumed, LocalDate.of(2027, 1, 14)))
        .containsExactly("2026-12-25", "2027-01-08");
  }

  @Test
  void aDeletedCourseSendsNone() throws Exception {
    pushApplied(anna, SyncRequests.delete("course", swimming));

    assertThat(daysReminded(FRIDAY, FRIDAY.plusDays(7))).isEmpty();
  }

  @Test
  void aDeletedChildsCourseSendsNone() throws Exception {
    pushApplied(anna, SyncRequests.delete("child", masha));

    assertThat(daysReminded(FRIDAY, FRIDAY.plusDays(7))).isEmpty();
  }

  @Test
  void aChildDeletedWhileTheStepRunsIsNotTakenForTheMembersOwnCourse() throws Exception {
    // What the step reads when the deletion lands between its reads: the Course, without its Child.
    jdbc.update("UPDATE child SET deleted = true WHERE id = ?", masha);

    stepAt(clock.at(FRIDAY, "09:00"));

    assertThat(reminders()).isEmpty();
  }

  @Test
  void aCorrectionAfterTheMorningSendsNothing() throws Exception {
    UUID paid = UUID.randomUUID();
    pushApplied(anna, payment(paid, swimming, 8, FRIDAY.toString()));
    stepAt(clock.at(FRIDAY, "09:00"));

    pushApplied(anna, SyncRequests.delete("course_payment", paid)); // due again, at 09:00
    clock.everyMinuteUntil(clock.at(FRIDAY, "10:00"), step::run);

    assertThat(reminders()).isEmpty();
  }

  @Test
  void afterDowntimeTheReminderIsSentWithinADayAndDroppedLater() throws Exception {
    stepAt(clock.at(FRIDAY, "08:00"));
    stepAt(clock.at(FRIDAY.plusDays(1), "08:30")); // down over Friday's morning
    assertThat(phones()).containsExactlyInAnyOrder(ANNA_PHONE, BORIS_PHONE);
    assertThat(reminders().get(0).payloadJson().get("day").asText()).isEqualTo("2026-12-25");

    gateway.reset();
    stepAt(clock.at(FRIDAY.plusDays(7), "08:00"));
    stepAt(clock.at(FRIDAY.plusDays(8), "09:30")); // more than a day after the next one's
    assertThat(reminders()).isEmpty();
  }

  // In Madrid the clocks go forward on the first of these Sundays and back on the second.
  @ParameterizedTest
  @ValueSource(strings = {"2026-03-29", "2026-10-25"})
  void aChangeOfTheClocksNeitherDropsNorDoublesTheReminder(LocalDate sunday) throws Exception {
    InstallationZone.in(
        MADRID,
        () -> {
          chessEveryDayFrom(sunday.minusDays(1));

          Instant mondayNoon = madrid(sunday.plusDays(1), "12:00");
          while (clock.instant().isBefore(mondayNoon)) {
            stepAt(clock.instant().plus(Duration.ofMinutes(30)));
          }

          assertThat(annasDays())
              .containsExactly(
                  sunday.minusDays(1).toString(), sunday.toString(), sunday.plusDays(1).toString());
        });
  }

  @Test
  void twoMorningsInOneCatchUpSendOnePushForTheLaterOne() throws Exception {
    // 09:00 on Saturday and on Sunday are 23 hours apart when the clocks go forward.
    InstallationZone.in(
        MADRID,
        () -> {
          LocalDate sunday = LocalDate.of(2026, 3, 29);
          chessEveryDayFrom(sunday.minusDays(1));
          stepAt(madrid(sunday.minusDays(1), "08:59"));

          stepAt(madrid(sunday, "09:00"));

          assertThat(annasDays()).containsExactly(sunday.toString());
        });
  }

  // --- helpers ---

  /** Anna creates a Course on Fridays from {@link #FRIDAY}; {@code more} starts with a comma. */
  void course(String personField, Object person, UUID id, String name, String more)
      throws Exception {
    course(personField, person, id, name, FRIDAY, more, FRIDAYS);
  }

  void course(
      String personField,
      Object person,
      UUID id,
      String name,
      LocalDate firstDay,
      String more,
      int... weekdays)
      throws Exception {
    String day = firstDay.toString();
    pushApplied(
        anna,
        courseWith(personField, person, id, name, day, more),
        schedule(NameBasedId.of(id, day), id, day, weekdays));
  }

  /**
   * Маша has «Шахматы» every day from {@code day}, before «Плавание» began; it is 11:00 of the day
   * before, and the step has run.
   */
  void chessEveryDayFrom(LocalDate day) throws Exception {
    clock.set(madrid(day.minusDays(1), "11:00"));
    course("childId", masha, chess, "Шахматы", day, "", 1, 2, 3, 4, 5, 6, 7);
    step.run();
  }

  static Instant madrid(LocalDate day, String time) {
    return LocalDateTime.of(day, LocalTime.parse(time)).atZone(MADRID).toInstant();
  }

  /** The days Anna is reminded of, with a step at 09:00 of each day from one to the other. */
  List<String> daysReminded(LocalDate from, LocalDate to) {
    for (LocalDate day = from; !day.isAfter(to); day = day.plusDays(1)) {
      stepAt(clock.at(day, "09:00"));
    }
    return annasDays();
  }

  List<String> annasDays() {
    return reminders().stream()
        .filter(sent -> sent.endpoint().equals(ANNA_PHONE))
        .map(sent -> sent.payloadJson().get("day").asText())
        .toList();
  }

  List<FakePushGateway.Push> reminders() {
    return gateway.pushes().stream()
        .filter(sent -> sent.payloadJson().get("type").asText().equals("courseReminder"))
        .toList();
  }

  List<String> phones() {
    return reminders().stream().map(FakePushGateway.Push::endpoint).toList();
  }

  void stepAt(Instant at) {
    clock.set(at);
    step.run();
  }
}
