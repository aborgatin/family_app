package io.github.aborgatin.familyapp.notifications;

import static io.github.aborgatin.familyapp.SyncRequests.pushApplied;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import io.github.aborgatin.familyapp.Browser;
import io.github.aborgatin.familyapp.FakePushGateway;
import io.github.aborgatin.familyapp.FreshInstallation;
import io.github.aborgatin.familyapp.PostgresTestcontainer;
import io.github.aborgatin.familyapp.PushDevices;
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
 * Checkpoints (spec #151 "Reminders", ticket #159): an item of a Goal list with a Due date reminds
 * its Owner like any todo item, but only while the Goal is ACTIVE and the Owner's Goals switch is
 * on. A Reminder skipped meanwhile is not sent later.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import({PostgresTestcontainer.class, TestClock.Config.class, FakePushGateway.Config.class})
class GoalListRemindersTest {

  static final String ANNA_PHONE = "https://web.push.apple.com/anna-phone";

  @Autowired MockMvc mvc;
  @Autowired JdbcTemplate jdbc;
  @Autowired FakePushGateway gateway;
  @Autowired TestClock clock;
  @Autowired SchedulerStep step;

  Browser anna;
  LocalDate today;
  final UUID marathon = UUID.randomUUID();
  final UUID steps = UUID.randomUUID();

  @BeforeEach
  void annaHasAnActiveGoalWithItsGoalListAtSevenInTheMorning() throws Exception {
    FreshInstallation.reset(jdbc);
    gateway.reset();
    today = LocalDate.now(clock.getZone());
    clock.set(at("07:00"));
    anna = SyncRequests.bootstrapAnna(mvc);
    PushDevices.switchNotifications(anna, true);
    PushDevices.subscribe(anna, ANNA_PHONE).andExpect(status().isNoContent());
    switchGoals(true);
    pushApplied(
        anna,
        SyncRequests.upsert(
            "goal",
            marathon,
            """
            {"year":%d,"name":"Марафон","status":"ACTIVE","progressKind":"NONE"}
            """
                .formatted(today.getYear())),
        SyncRequests.upsert(
            "list",
            steps,
            "{\"name\":\"Задачи\",\"kind\":\"TODO\",\"visibility\":\"PRIVATE\",\"goalId\":\"%s\"}"
                .formatted(marathon)));
    step.run(); // the previous step, at 07:00
  }

  @Test
  void aCheckpointOfAnActiveGoalRemindsItsOwner() throws Exception {
    checkpoint("Купить кроссовки", "10:00");

    runEveryMinuteUntil(at("10:00"));

    assertThat(reminders()).extracting(FakePushGateway.Push::endpoint).containsExactly(ANNA_PHONE);
    assertThat(reminders().get(0).payloadJson().get("itemName").asText())
        .isEqualTo("Купить кроссовки");
  }

  @Test
  void aCheckpointOfAPausedGoalRemindsNobodyEvenWhenItIsActiveAgainLater() throws Exception {
    checkpoint("Купить кроссовки", "10:00");
    setStatus("PAUSED");

    runEveryMinuteUntil(at("10:30"));
    assertThat(reminders()).isEmpty();

    setStatus("ACTIVE");
    runEveryMinuteUntil(at("12:00"));
    assertThat(reminders()).isEmpty();
  }

  @Test
  void aCheckpointOfAnAchievedGoalRemindsNobody() throws Exception {
    checkpoint("Купить кроссовки", "10:00");
    setStatus("ACHIEVED");

    runEveryMinuteUntil(at("10:30"));

    assertThat(reminders()).isEmpty();
  }

  @Test
  void aCheckpointOfADroppedGoalRemindsNobody() throws Exception {
    checkpoint("Купить кроссовки", "10:00");
    setStatus("DROPPED");

    runEveryMinuteUntil(at("10:30"));

    assertThat(reminders()).isEmpty();
  }

  @Test
  void aCheckpointRemindsNobodyWhileTheGoalsSwitchIsOffNorAfterItIsOnAgain() throws Exception {
    checkpoint("Купить кроссовки", "10:00");
    switchGoals(false);

    runEveryMinuteUntil(at("10:30"));
    assertThat(reminders()).isEmpty();

    switchGoals(true);
    runEveryMinuteUntil(at("12:00"));
    assertThat(reminders()).isEmpty();
  }

  @Test
  void aGoalActiveAgainBeforeTheMomentRemindsAtIt() throws Exception {
    checkpoint("Купить кроссовки", "10:00");
    setStatus("PAUSED");
    runEveryMinuteUntil(at("09:00"));
    setStatus("ACTIVE");

    runEveryMinuteUntil(at("10:00"));

    assertThat(reminders()).hasSize(1);
  }

  // --- helpers ---

  void switchGoals(boolean on) throws Exception {
    anna.putJson("/api/goals/switch", "{\"enabled\":" + on + "}").andExpect(status().isOk());
  }

  void setStatus(String status) throws Exception {
    pushApplied(
        anna, SyncRequests.upsert("goal", marathon, "{\"status\":\"%s\"}".formatted(status)));
  }

  void checkpoint(String text, String time) throws Exception {
    pushApplied(
        anna,
        SyncRequests.upsert(
            "item",
            UUID.randomUUID(),
            "{\"listId\":\"%s\",\"text\":\"%s\",\"dueDate\":\"%s\",\"dueTime\":\"%s\"}"
                .formatted(steps, text, today, time)));
  }

  List<FakePushGateway.Push> reminders() {
    return gateway.pushes().stream()
        .filter(sent -> sent.payloadJson().get("type").asText().equals("reminder"))
        .toList();
  }

  void runEveryMinuteUntil(Instant until) {
    while (clock.instant().isBefore(until)) {
      Instant next = clock.instant().plus(Duration.ofMinutes(1));
      clock.set(next.isAfter(until) ? until : next);
      step.run();
    }
  }

  Instant at(String time) {
    return LocalDateTime.of(today, LocalTime.parse(time)).atZone(clock.getZone()).toInstant();
  }
}
