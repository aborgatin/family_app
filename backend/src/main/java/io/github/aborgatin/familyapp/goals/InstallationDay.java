package io.github.aborgatin.familyapp.goals;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;

/** Today in the installation's time zone: the day the module's date checks are made against. */
final class InstallationDay {

  private InstallationDay() {}

  static LocalDate today(Clock clock) {
    return LocalDate.ofInstant(clock.instant(), ZoneId.systemDefault());
  }
}
