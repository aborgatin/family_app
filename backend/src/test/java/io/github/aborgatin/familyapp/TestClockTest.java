package io.github.aborgatin.familyapp;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/** The test helper's own contract: one zone, and every view of it follows {@code set}. */
class TestClockTest {

  private final TestClock clock = new TestClock.Config().testClock();

  @Test
  void runsInTheInstallationsZone() {
    assertThat(clock.getZone()).isEqualTo(ZoneId.systemDefault());
  }

  @Test
  void setTodayIsTodayInItsOwnZone() {
    LocalDate day = LocalDate.of(2026, 3, 10);
    clock.setToday(day);
    assertThat(LocalDate.now(clock)).isEqualTo(day);
  }

  @Test
  void atIsThatTimeOfTheDayInItsOwnZone() {
    LocalDate day = LocalDate.of(2026, 3, 10);
    clock.set(clock.at(day, "09:30"));
    assertThat(LocalDateTime.now(clock)).isEqualTo(LocalDateTime.of(2026, 3, 10, 9, 30));
  }

  @Test
  void aClockInAnotherZoneFollowsLaterSets() {
    Clock utc = clock.withZone(ZoneOffset.UTC);
    Instant later = Instant.parse("2030-06-01T08:00:00Z");
    clock.set(later);
    assertThat(utc.instant()).isEqualTo(later);
    assertThat(utc.getZone()).isEqualTo(ZoneOffset.UTC);
  }

  @Test
  void everyMinuteUntilRunsTheStepAtEachMinuteAndAtTheEnd() {
    Instant start = Instant.parse("2030-06-01T08:00:00Z");
    clock.set(start);
    List<Instant> runs = new ArrayList<>();

    clock.everyMinuteUntil(start.plusSeconds(150), () -> runs.add(clock.instant()));

    assertThat(runs)
        .containsExactly(start.plusSeconds(60), start.plusSeconds(120), start.plusSeconds(150));
  }
}
