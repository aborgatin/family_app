package io.github.aborgatin.familyapp;

import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneId;

/**
 * Now as a wall-clock date and time in the installation's time zone (the JVM's default, set by
 * {@code TZ}): what a record's date and time, written as the Member said them, are compared with.
 */
public final class InstallationTime {

  private InstallationTime() {}

  /** The clock's now in the installation's zone. */
  public static LocalDateTime now(Clock clock) {
    return LocalDateTime.ofInstant(clock.instant(), ZoneId.systemDefault());
  }
}
