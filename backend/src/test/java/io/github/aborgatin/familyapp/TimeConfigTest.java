package io.github.aborgatin.familyapp;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;

/**
 * The Clock bean reads the system clock, unless {@code scripts/screenshot.sh --date} shifts it with
 * the screenshot profile and {@code screenshot.clock-start} together; the property alone stops the
 * app (backend.md "Configuration").
 */
class TimeConfigTest {

  private final TimeConfig config = new TimeConfig();

  @Test
  void withoutThePropertyTheClockIsTheSystemsInUtc() {
    Clock clock = config.clock(new MockEnvironment());

    assertThat(clock.getZone()).isEqualTo(ZoneOffset.UTC);
    assertThat(Duration.between(Clock.systemUTC().instant(), clock.instant()).abs())
        .isLessThan(Duration.ofSeconds(5));
  }

  @Test
  void theScreenshotProfileAndThePropertyShiftItToThatLocalTimeAndItRunsOn() throws Exception {
    MockEnvironment environment =
        new MockEnvironment().withProperty(TimeConfig.CLOCK_START, "2027-06-18T10:00");
    environment.setActiveProfiles(TimeConfig.SCREENSHOT_PROFILE);

    Clock clock = config.clock(environment);

    Instant target =
        LocalDateTime.of(2027, 6, 18, 10, 0).atZone(ZoneId.systemDefault()).toInstant();
    Instant first = clock.instant();
    assertThat(Duration.between(target, first).abs()).isLessThan(Duration.ofSeconds(5));
    Thread.sleep(20);
    assertThat(clock.instant()).isAfter(first);
  }

  @Test
  void thePropertyWithoutTheProfileStopsTheApp() {
    MockEnvironment environment =
        new MockEnvironment().withProperty(TimeConfig.CLOCK_START, "2027-06-18T10:00");

    assertThatThrownBy(() -> config.clock(environment))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("screenshot.clock-start");
  }
}
