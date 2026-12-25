package io.github.aborgatin.familyapp.lessons;

import io.github.aborgatin.familyapp.error.FieldErrors;
import io.github.aborgatin.familyapp.sync.Operation;
import java.math.BigDecimal;
import org.springframework.lang.Nullable;

/** The checks of what a Course's Package and its Payments both carry (spec #330 "Limits"). */
final class LessonFields {

  /** The most Lessons in a Package or a Payment, already paid for, or owed. */
  static final int MOST_LESSONS = 100;

  private static final BigDecimal HIGHEST_SUM = BigDecimal.valueOf(1_000_000);

  private LessonFields() {}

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
