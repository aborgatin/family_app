package io.github.aborgatin.familyapp.goals;

import java.util.Locale;

/**
 * The period a Habit's N times are counted in. The sync writes its name; reads give its lower-case
 * {@link #code}.
 */
public enum HabitPeriod {
  DAY(1),
  WEEK(7),
  MONTH(28);

  /** The most times per period: once a day, seven times a week, 28 times a month. */
  final int mostTimes;

  HabitPeriod(int mostTimes) {
    this.mostTimes = mostTimes;
  }

  /** The lower-case code reads give: {@code day}, {@code week}, {@code month}. */
  public String code() {
    return name().toLowerCase(Locale.ROOT);
  }
}
