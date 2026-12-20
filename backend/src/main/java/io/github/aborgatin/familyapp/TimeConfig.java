package io.github.aborgatin.familyapp;

import io.github.aborgatin.familyapp.time.InstallationTime;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;

/**
 * The one {@link Clock} every class takes by injection, so a test can replace it with a fixed clock
 * (backend.md "Testing"). {@code ClockTest} fails on {@code Clock.system…()} anywhere else.
 *
 * <p>{@code scripts/screenshot.sh --date} shifts it: with the profile {@value #SCREENSHOT_PROFILE}
 * active, {@value #CLOCK_START} (a local date-time in the installation's zone, {@code
 * 2027-06-18T10:00}) is what the clock reads at startup, and it runs on from there. The property
 * without the profile stops the app at startup, so a stray variable never moves production's time
 * (backend.md "Configuration").
 */
@Configuration(proxyBeanMethods = false)
class TimeConfig {

  static final String SCREENSHOT_PROFILE = "screenshot";
  static final String CLOCK_START = "screenshot.clock-start";

  private static final Logger log = LoggerFactory.getLogger(TimeConfig.class);

  @Bean
  Clock clock(Environment environment) {
    Clock system = Clock.systemUTC();
    String start = environment.getProperty(CLOCK_START, "");
    if (start.isBlank()) {
      return system;
    }
    if (!environment.matchesProfiles(SCREENSHOT_PROFILE)) {
      throw new IllegalStateException(
          CLOCK_START
              + " (SCREENSHOT_CLOCK_START) is set, but the profile "
              + SCREENSHOT_PROFILE
              + " is not active: only scripts/screenshot.sh shifts the clock");
    }
    Instant target = LocalDateTime.parse(start).atZone(InstallationTime.zone()).toInstant();
    log.warn("Clock shifted for screenshots: it read {} at startup", target);
    return Clock.offset(system, Duration.between(system.instant(), target));
  }
}
