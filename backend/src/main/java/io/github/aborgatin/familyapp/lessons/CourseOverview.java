package io.github.aborgatin.familyapp.lessons;

import io.github.aborgatin.familyapp.family.Person;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.springframework.lang.Nullable;

/**
 * A Course and how it stands on a day ({@link Courses}).
 *
 * @param person whose it is: a Child's or a Member's own
 * @param packageLessons how many Lessons are usually paid for at once
 * @param packageSum what they cost, {@code null} when not given
 * @param packageCurrency {@code EUR} or {@code RUB}, there without a sum too
 * @param finishedDay its last day once it is finished, {@code null} while it goes on
 * @param standing its count, whether it is due a Payment, its next and past Lessons
 * @param payments its Payments, newest first
 */
public record CourseOverview(
    UUID id,
    Person person,
    String name,
    int packageLessons,
    @Nullable BigDecimal packageSum,
    String packageCurrency,
    @Nullable LocalDate finishedDay,
    CourseStanding standing,
    List<Payment> payments) {

  /**
   * A Payment of the Course.
   *
   * @param recordedById the Member who recorded it
   * @param via the Assistant it was recorded through, {@code null} for none
   */
  public record Payment(
      UUID id,
      LocalDate paidDay,
      int lessons,
      @Nullable BigDecimal sum,
      String currency,
      UUID recordedById,
      @Nullable String via) {}
}
