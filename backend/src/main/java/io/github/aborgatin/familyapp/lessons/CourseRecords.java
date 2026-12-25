package io.github.aborgatin.familyapp.lessons;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.springframework.lang.Nullable;

/**
 * What is stored of one Course that its Lessons and its count come from; the lists are in any
 * order, without deleted rows.
 */
record CourseRecords(
    LocalDate firstDay,
    @Nullable LocalDate finishedDay,
    @Nullable LocalDate resumedDay,
    int alreadyPaid,
    Course.DueAt dueAt,
    List<ScheduleVersion> schedules,
    List<CourseBreak.Days> breaks,
    List<PaidLessons> payments,
    List<Change> changes) {

  /** A schedule version: its weekdays, ISO numbers, from the day it applies from. */
  record ScheduleVersion(LocalDate appliesFrom, List<Integer> weekdays) {}

  /** What the rule reads of a Payment. */
  record PaidLessons(int lessons, LocalDate paidDay) {}

  /**
   * A cancelled, moved or added Lesson; {@code scheduledDay} is {@code null} for an added one, and
   * only that one's {@code id} is read.
   */
  record Change(
      @Nullable UUID id,
      @Nullable LocalDate scheduledDay,
      LocalDate day,
      boolean cancelled,
      boolean stillCounts) {}
}
