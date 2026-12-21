package io.github.aborgatin.familyapp.goals;

import io.github.aborgatin.familyapp.time.InstallationTime;
import java.time.Clock;
import java.time.LocalDate;

/** Today in the installation's time zone: the day the module's date checks are made against. */
public final class InstallationDay {

  private InstallationDay() {}

  public static LocalDate today(Clock clock) {
    return InstallationTime.today(clock);
  }
}
