package io.github.aborgatin.familyapp.lessons;

import io.github.aborgatin.familyapp.family.Person;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import org.springframework.lang.Nullable;

/**
 * A Course and how it stands on a day ({@link Courses}).
 *
 * @param person whose it is: a Child's or a Member's own
 * @param packageLessons how many Lessons are usually paid for at once
 * @param packageSum what they cost, {@code null} when not given
 * @param packageCurrency there without a sum too
 * @param firstDay the day it was created: it has no Lesson before it
 * @param finishedDay its last day once it is finished, {@code null} while it goes on
 * @param standing its count, whether it is due a Payment, its next and past Lessons
 * @param payments its Payments, newest first
 * @param records what its Lessons are worked out from, for this module alone
 */
public record CourseOverview(
    UUID id,
    Person person,
    String name,
    int packageLessons,
    @Nullable BigDecimal packageSum,
    Currency packageCurrency,
    LocalDate firstDay,
    @Nullable LocalDate finishedDay,
    CourseStanding standing,
    List<Payment> payments,
    CourseRecords records) {

  /** The most Lessons in a Package or a Payment. */
  public static final int MOST_LESSONS = LessonFields.MOST_LESSONS;

  /**
   * Whether a Lesson may be added on, or moved to, {@code day}, as the app allows it ({@code
   * lessonLimits.ts}): from the first day to a year after {@code today}, moved in a finished Course
   * to its last day. The push alone gives a day's leeway and doesn't look at the last day.
   */
  public boolean takesLessonOn(LocalDate day, LocalDate today) {
    return !day.isBefore(firstDay)
        && !day.isAfter(Objects.requireNonNullElseGet(finishedDay, () -> today.plusYears(1)));
  }

  /**
   * Whether it has a Lesson on {@code day} by its schedule, outside its Breaks. A Lesson moved from
   * a day that has none any more exists only by its change: put back on that day it would be gone.
   */
  public boolean hasScheduledLesson(LocalDate day) {
    return LessonsRule.hasScheduledLesson(records, day);
  }

  /**
   * Whether the Lesson of {@code scheduledDay} would still be one of its Lessons moved to {@code
   * day}. Always, while the schedule has one on its scheduled day; once a Break, a new schedule or
   * finishing took it away, only on a day it could have been moved to before that.
   */
  public boolean keepsMove(LocalDate scheduledDay, LocalDate day) {
    return LessonsRule.keepsMove(records, scheduledDay, day);
  }

  /** Whether a Payment may be recorded for {@code day}: from a year ago to {@code today}. */
  public static boolean takesPaymentOn(LocalDate day, LocalDate today) {
    return !day.isAfter(today) && !day.isBefore(today.minusYears(1));
  }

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
      Currency currency,
      UUID recordedById,
      @Nullable String via) {}
}
