package io.github.aborgatin.familyapp.lessons;

import java.time.LocalDate;
import java.util.UUID;
import org.springframework.lang.Nullable;

/**
 * One Lesson of a Course; with only its {@code day} it goes as scheduled. Two may share a day.
 *
 * @param day the day it is on
 * @param movedFrom the scheduled day of a Lesson moved to another one
 * @param addedId the id of an added Lesson (its {@code lesson_change})
 * @param cancelled it doesn't take place
 * @param stillCounts cancelled, it uses up a paid Lesson all the same
 */
public record Lesson(
    LocalDate day,
    @Nullable LocalDate movedFrom,
    @Nullable UUID addedId,
    boolean cancelled,
    boolean stillCounts) {

  /** Whether it uses up a paid one once its day is over. */
  public boolean usesUpOne() {
    return !cancelled || stillCounts;
  }

  /** The day of the schedule it is of, wherever it was moved; {@code null} for an added one. */
  @Nullable
  public LocalDate scheduledDay() {
    if (addedId != null) {
      return null;
    }
    return movedFrom == null ? day : movedFrom;
  }

  /**
   * The id of its {@code lesson_change}, stored or not: the same wherever it is moved, one per
   * Lesson of the Course.
   */
  public UUID changeId(UUID courseId) {
    return addedId == null ? LessonChange.idOf(courseId, scheduledDay()) : addedId;
  }

  /** Whether it differs from the schedule: cancelled, moved or added. */
  boolean changed() {
    return movedFrom != null || addedId != null || cancelled;
  }
}
