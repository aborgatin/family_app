package io.github.aborgatin.familyapp.lessons;

import io.github.aborgatin.familyapp.error.FieldErrors;
import io.github.aborgatin.familyapp.sync.Operation;
import io.github.aborgatin.familyapp.time.InstallationTime;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import org.springframework.lang.Nullable;

/** The checks that more than one table of a Course needs (spec #330 "Limits"). */
final class LessonFields {

  /** The most Lessons in a Package or a Payment, already paid for, or owed. */
  static final int MOST_LESSONS = 100;

  private static final BigDecimal HIGHEST_SUM = BigDecimal.valueOf(1_000_000);

  private LessonFields() {}

  /**
   * Whether a schedule version may apply from {@code day}, a Break begin on it, or a Lesson be
   * added on it or moved to it: from the Course's first day to {@link #latestDay}.
   */
  static boolean isCourseDay(LocalDate day, Course course, Clock clock) {
    return !day.isBefore(course.firstDay()) && !day.isAfter(latestDay(clock));
  }

  /** A year ahead, with a day's leeway for a device in another time zone. */
  static LocalDate latestDay(Clock clock) {
    return InstallationTime.today(clock).plusYears(1).plusDays(1);
  }

  /** A whole number of Lessons, {@code least} to {@link #MOST_LESSONS}. */
  @Nullable
  static Integer wholeNumber(String field, Operation operation, int least, FieldErrors errors) {
    Double number = operation.number(field);
    if (number == null) {
      errors.add(field, FieldErrors.REQUIRED);
      return null;
    }
    if (!FieldErrors.isWhole(number) || number < least || number > MOST_LESSONS) {
      errors.add(field, FieldErrors.VALUE_INVALID);
      return null;
    }
    return number.intValue();
  }

  /** An optional sum of money: above 0, up to 1 000 000, with two decimals. */
  @Nullable
  static BigDecimal sum(String field, Operation operation, FieldErrors errors) {
    Double number = operation.number(field);
    if (number == null) {
      return null;
    }
    BigDecimal sum = BigDecimal.valueOf(number).stripTrailingZeros();
    if (sum.signum() <= 0 || sum.compareTo(HIGHEST_SUM) > 0 || sum.scale() > 2) {
      errors.add(field, FieldErrors.VALUE_INVALID);
      return null;
    }
    return sum;
  }
}
