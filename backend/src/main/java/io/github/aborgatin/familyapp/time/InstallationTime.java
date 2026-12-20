package io.github.aborgatin.familyapp.time;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;

/**
 * The installation's time zone (the JVM's default, set by {@code TZ}) and now in it as a wall-clock
 * date and time: what a record's date and time, written as the Member said them, are compared with.
 * The one class that reads the default zone ({@code ClockTest}).
 */
public final class InstallationTime {

  private InstallationTime() {}

  /** The installation's time zone. */
  public static ZoneId zone() {
    return ZoneId.systemDefault();
  }

  /** The clock's now in the installation's zone. */
  public static LocalDateTime now(Clock clock) {
    return at(clock.instant());
  }

  /** The clock's day in the installation's zone. */
  public static LocalDate today(Clock clock) {
    return LocalDate.ofInstant(clock.instant(), zone());
  }

  /** An instant as a wall-clock date and time in the installation's zone. */
  public static LocalDateTime at(Instant instant) {
    return LocalDateTime.ofInstant(instant, zone());
  }
}
