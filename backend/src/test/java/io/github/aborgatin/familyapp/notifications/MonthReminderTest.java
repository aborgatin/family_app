package io.github.aborgatin.familyapp.notifications;

import static io.github.aborgatin.familyapp.SyncRequests.pushApplied;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import io.github.aborgatin.familyapp.Browser;
import io.github.aborgatin.familyapp.FakePushGateway;
import io.github.aborgatin.familyapp.FreshInstallation;
import io.github.aborgatin.familyapp.PostgresTestcontainer;
import io.github.aborgatin.familyapp.SyncRequests;
import io.github.aborgatin.familyapp.TestClock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;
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
 * The month Reminder (spec #151 "Reminders", ticket #163): on the 1st, at {@code
 * REMINDER_MORNING_TIME} (09:00 here) in the installation's time zone, a Member with the Goals
 * switch on and no Area rating for the month just ended is asked to rate it, once.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import({PostgresTestcontainer.class, TestClock.Config.class, FakePushGateway.Config.class})
class MonthReminderTest {

  static final String ANNA_PHONE = "https://web.push.apple.com/anna-phone";
  static final String BORIS_PHONE = "https://web.push.apple.com/boris-phone";

  /** The 1st of December: the month just ended is November. */
  static final LocalDate FIRST = LocalDate.of(2026, 12, 1);

  @Autowired MockMvc mvc;
  @Autowired JdbcTemplate jdbc;
  @Autowired FakePushGateway gateway;
  @Autowired TestClock clock;
  @Autowired SchedulerStep step;

  Browser anna;
  final UUID sport = UUID.randomUUID();

  @BeforeEach
  void annaUsesGoalsAtSevenOnTheFirst() throws Exception {
    FreshInstallation.reset(jdbc);
    gateway.reset();
    clock.set(at(FIRST, "07:00"));
    anna = SyncRequests.bootstrapAnna(mvc);
    PushSubscriptionsTest.switchNotifications(anna, true);
    PushSubscriptionsTest.subscribe(anna, ANNA_PHONE).andExpect(status().isNoContent());
    switchGoals(anna, true);
    pushApplied(
        anna, SyncRequests.upsert("life_area", sport, "{\"name\":\"Спорт\",\"position\":1}"));
    step.run(); // the previous step, at 07:00
  }

  @Test
  void anUnratedMonthIsRemindedOnTheFirstAtTheMorningTime() throws Exception {
    runEveryMinuteUntil(at(FIRST, "08:59"));
    assertThat(monthReminders()).isEmpty();

    runEveryMinuteUntil(at(FIRST, "09:00"));

    assertThat(monthReminders())
        .extracting(FakePushGateway.Push::endpoint)
        .containsExactly(ANNA_PHONE);
    JsonNode payload = monthReminders().get(0).payloadJson();
    assertThat(payload.get("month").asText()).isEqualTo("2026-11");
    assertThat(payload.get("url").asText()).isEqualTo("/goals/reviews/2026-11");
  }

  @Test
  void aRatedMonthIsNotReminded() throws Exception {
    rate(anna, sport, "2026-11");

    runEveryMinuteUntil(at(FIRST, "10:00"));

    assertThat(monthReminders()).isEmpty();
  }

  @Test
  void aRatingOfTheCurrentMonthOnlyStillReminds() throws Exception {
    rate(anna, sport, "2026-12");

    runEveryMinuteUntil(at(FIRST, "10:00"));

    assertThat(monthReminders()).hasSize(1);
  }

  @Test
  void aMemberWithTheGoalsSwitchOffIsNotReminded() throws Exception {
    switchGoals(anna, false);

    runEveryMinuteUntil(at(FIRST, "10:00"));

    assertThat(monthReminders()).isEmpty();
  }

  @Test
  void aMemberWithTheNotificationsSwitchOffIsNotReminded() throws Exception {
    PushSubscriptionsTest.switchNotifications(anna, false);

    runEveryMinuteUntil(at(FIRST, "10:00"));

    assertThat(monthReminders()).isEmpty();
  }

  @Test
  void aMemberWhoNeverTurnedGoalsOnIsNotReminded() throws Exception {
    Browser boris = SyncRequests.loginBoris(mvc, jdbc);
    PushSubscriptionsTest.switchNotifications(boris, true);
    PushSubscriptionsTest.subscribe(boris, BORIS_PHONE).andExpect(status().isNoContent());

    runEveryMinuteUntil(at(FIRST, "10:00"));

    assertThat(monthReminders())
        .extracting(FakePushGateway.Push::endpoint)
        .containsExactly(ANNA_PHONE);
  }

  @Test
  void theReminderIsSentOnceAndNotRepeatedLaterInTheMonth() throws Exception {
    runEveryMinuteUntil(at(FIRST, "09:30"));
    stepAt(at(FIRST.plusDays(1), "09:00"));
    stepAt(at(FIRST.plusDays(14), "09:00"));

    assertThat(monthReminders()).hasSize(1);
  }

  @Test
  void afterDowntimeTheReminderIsSentWithinADayAndDroppedLater() throws Exception {
    stepAt(at(FIRST, "08:00"));
    stepAt(at(FIRST, "20:00")); // down from 08:00 to 20:00
    assertThat(monthReminders()).hasSize(1);

    gateway.reset();
    stepAt(at(FIRST.plusMonths(1), "08:00"));
    stepAt(at(FIRST.plusMonths(1).plusDays(2), "12:00")); // down over the 1st of January
    assertThat(monthReminders()).isEmpty();
  }

  // --- helpers ---

  static void switchGoals(Browser member, boolean on) throws Exception {
    member.putJson("/api/goals/switch", "{\"enabled\":" + on + "}").andExpect(status().isOk());
  }

  static void rate(Browser member, UUID lifeAreaId, String month) throws Exception {
    pushApplied(
        member,
        SyncRequests.upsert(
            "area_rating",
            UUID.randomUUID(),
            "{\"lifeAreaId\":\"%s\",\"month\":\"%s\",\"value\":7}".formatted(lifeAreaId, month)));
  }

  List<FakePushGateway.Push> monthReminders() {
    return gateway.pushes().stream()
        .filter(sent -> sent.payloadJson().get("type").asText().equals("monthReminder"))
        .toList();
  }

  void stepAt(Instant at) {
    clock.set(at);
    step.run();
  }

  void runEveryMinuteUntil(Instant until) {
    while (clock.instant().isBefore(until)) {
      Instant next = clock.instant().plus(Duration.ofMinutes(1));
      clock.set(next.isAfter(until) ? until : next);
      step.run();
    }
  }

  Instant at(LocalDate day, String time) {
    return LocalDateTime.of(day, LocalTime.parse(time)).atZone(clock.getZone()).toInstant();
  }
}
