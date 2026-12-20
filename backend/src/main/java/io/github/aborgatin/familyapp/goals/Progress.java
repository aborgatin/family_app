package io.github.aborgatin.familyapp.goals;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Collection;

/**
 * A Goal's progress in percent by its Progress kind (GLOSSARY). The server's port of the web's
 * rules ({@code web/src/features/goals/goalRules.ts}, spec #167 "Java ports"); both run {@code
 * web/src/features/goals/cases/progress.json}. Computed in doubles, as the web does.
 */
final class Progress {

  private Progress() {}

  /**
   * Number: (current − start) / (target − start), clamped to 0–100, so it counts down when the
   * target is below the start.
   */
  static double number(BigDecimal start, BigDecimal target, BigDecimal current) {
    double progress =
        (100 * (current.doubleValue() - start.doubleValue()))
            / (target.doubleValue() - start.doubleValue());
    return Math.min(100, Math.max(0, progress));
  }

  /** By tasks: the Goal list's Done items out of all of them; 0 for a Goal list with none. */
  static double steps(int done, int all) {
    return all == 0 ? 0 : (100.0 * done) / all;
  }

  /** How many of a Habit's Check-in days are in {@code year}: what a From habit Goal counts. */
  static int checkInsIn(int year, Collection<LocalDate> days) {
    return (int) days.stream().filter(day -> day.getYear() == year).count();
  }

  /** From habit: the Check-ins counted out of the target, clamped to 100. */
  static double habit(int counted, int target) {
    return Math.min(100, (100.0 * counted) / target);
  }
}
