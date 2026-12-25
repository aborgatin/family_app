package io.github.aborgatin.familyapp.lessons;

import io.github.aborgatin.familyapp.lessons.CourseRecords.Change;
import io.github.aborgatin.familyapp.lessons.CourseRecords.PaidLessons;
import io.github.aborgatin.familyapp.lessons.CourseRecords.ScheduleVersion;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.NavigableMap;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import java.util.stream.Stream;
import org.springframework.lang.Nullable;

/**
 * The Lessons of a Course, its count of paid ones left and whether it is due a Payment (GLOSSARY
 * "Lessons"), computed from its records and a day, never stored (ADR-0017). Pure: whoever calls
 * says what day it is. The server's copy of the web's {@code courseLessons.ts}: both run the
 * example cases {@code web/src/features/lessons/cases/courseLessons.json}, so a change to the rule
 * starts there.
 */
final class LessonsRule {

  /** How many of the next Lessons are given, whatever they are. */
  private static final int NEXT_LESSONS = 3;

  /**
   * By day; on one day the scheduled Lesson, then the moved ones by their scheduled day, then the
   * added ones by id as text (a {@code UUID}'s own order is another one), as every device does.
   */
  private static final Comparator<Lesson> IN_ORDER =
      Comparator.comparing(Lesson::day)
          .thenComparing(lesson -> lesson.addedId() == null ? "" : lesson.addedId().toString())
          .thenComparing(Lesson::movedFrom, Comparator.nullsFirst(Comparator.naturalOrder()));

  private final CourseRecords course;
  private final LocalDate today;

  /** The weekdays of each schedule version, by the day it applies from. */
  private final NavigableMap<LocalDate, List<Integer>> versions;

  private LessonsRule(CourseRecords course, LocalDate today) {
    this.course = course;
    this.today = today;
    this.versions =
        course.schedules().stream()
            .collect(
                Collectors.toMap(
                    ScheduleVersion::appliesFrom,
                    ScheduleVersion::weekdays,
                    (one, other) -> other,
                    TreeMap::new));
  }

  /** How the Course stands on the day {@code today}. */
  static CourseStanding standing(CourseRecords course, LocalDate today) {
    return new LessonsRule(course, today).standing();
  }

  /**
   * Whether the Course has a Lesson on {@code day} by its schedule: from its first day to the last
   * one of a finished Course, outside its Breaks. What a change makes of that Lesson doesn't
   * matter.
   */
  static boolean hasScheduledLesson(CourseRecords course, LocalDate day) {
    LessonsRule rule = new LessonsRule(course, day);
    return !day.isBefore(course.firstDay()) && !rule.isAfterLast(day) && rule.hasLessonOn(day);
  }

  /**
   * Whether the Lesson of {@code scheduledDay} is one of the Course's when it is on {@code day}:
   * the schedule has one on its scheduled day, or it was moved away before that day lost it.
   */
  static boolean keepsMove(CourseRecords course, LocalDate scheduledDay, LocalDate day) {
    return new LessonsRule(course, day).keepsMove(scheduledDay, day);
  }

  private CourseStanding standing() {
    List<Lesson> lessons = lessons();
    List<Lesson> past =
        lessons.stream().filter(lesson -> lesson.day().isBefore(today)).toList().reversed();
    List<Lesson> toCome = lessons.subList(past.size(), lessons.size());
    List<Lesson> next =
        IntStream.range(0, toCome.size())
            .filter(index -> index < NEXT_LESSONS || toCome.get(index).changed())
            .mapToObj(toCome::get)
            .toList();
    int paid =
        course.alreadyPaid() + course.payments().stream().mapToInt(PaidLessons::lessons).sum();
    int left = paid - (int) past.stream().filter(Lesson::usesUpOne).count();
    return new CourseStanding(left, isDue(left, next, past), next, past);
  }

  /** The past Lessons and the next ones, in order: the schedule's up to {@link #NEXT_LESSONS}. */
  private List<Lesson> lessons() {
    List<Change> changes = course.changes().stream().filter(this::isKept).toList();
    List<Lesson> lessons =
        new ArrayList<>(
            scheduledLessons(
                changes.stream()
                    .flatMap(change -> Stream.ofNullable(change.scheduledDay()))
                    .collect(Collectors.toSet())));
    changes.stream()
        .map(LessonsRule::changedLesson)
        .filter(lesson -> !isAfterLast(lesson.day()))
        .forEach(lessons::add);
    lessons.sort(IN_ORDER);
    return lessons;
  }

  /**
   * The Lessons that go as scheduled, from the Course's first day to the third one still to come:
   * the days of the schedule outside the Breaks, without the {@code changed} ones. The walk ends
   * earlier at a last version without weekdays, a Break without a last day or the day the Course
   * was finished on.
   */
  private List<Lesson> scheduledLessons(Set<LocalDate> changed) {
    List<Lesson> lessons = new ArrayList<>();
    int toCome = 0;
    for (LocalDate day = course.firstDay();
        toCome < NEXT_LESSONS && !isAfterLast(day) && !isWithoutLessonsFrom(day);
        day = day.plusDays(1)) {
      if (!hasLessonOn(day) || changed.contains(day)) {
        continue;
      }
      lessons.add(new Lesson(day, null, null, false, false));
      if (!day.isBefore(today)) {
        toCome++;
      }
    }
    return lessons;
  }

  /** Whether the schedule has no Lesson on {@code day} nor on any later one. */
  private boolean isWithoutLessonsFrom(LocalDate day) {
    Map.Entry<LocalDate, List<Integer>> version = inForce(day);
    return version == null
        || (version.getValue().isEmpty() && version.getKey().equals(versions.lastKey()))
        || course.breaks().stream().anyMatch(days -> days.lastDay() == null && days.has(day));
  }

  /** Whether {@code day} is a weekday of the schedule outside the Breaks. */
  private boolean hasLessonOn(LocalDate day) {
    return isScheduled(day) && !isInBreak(day);
  }

  private boolean isScheduled(LocalDate day) {
    Map.Entry<LocalDate, List<Integer>> version = inForce(day);
    return version != null && version.getValue().contains(day.getDayOfWeek().getValue());
  }

  private boolean isInBreak(LocalDate day) {
    return course.breaks().stream().anyMatch(days -> days.has(day));
  }

  /** Whether the Course is finished and {@code day} is after its last one. */
  private boolean isAfterLast(LocalDate day) {
    return course.finishedDay() != null && day.isAfter(course.finishedDay());
  }

  /**
   * The version in force on {@code day}: the latest that applies by then. Before the first one's
   * day (made on a device whose calendar is a day ahead) it is that first one; {@code null} without
   * any.
   */
  @Nullable
  private Map.Entry<LocalDate, List<Integer>> inForce(LocalDate day) {
    Map.Entry<LocalDate, List<Integer>> version = versions.floorEntry(day);
    return version == null ? versions.firstEntry() : version;
  }

  /**
   * Whether the change is of a Lesson the Course has: an added one, or one {@code keepsMove} keeps.
   */
  private boolean isKept(Change change) {
    LocalDate scheduledDay = change.scheduledDay();
    return scheduledDay == null || keepsMove(scheduledDay, change.day());
  }

  /**
   * A Lesson moved away before its scheduled day lost it stays: moved to a day before the schedule
   * version (or the finishing) that took the day away, or out of the Break the day is in.
   */
  private boolean keepsMove(LocalDate scheduledDay, LocalDate day) {
    return !scheduledDay.isBefore(course.firstDay())
        && hadLesson(scheduledDay, day)
        && course.breaks().stream().noneMatch(days -> days.has(scheduledDay) && days.has(day));
  }

  /**
   * Whether the weekday of {@code scheduledDay} is in the schedule version in force on it or, for a
   * Lesson moved to an earlier {@code day}, in one in force between the two.
   */
  private boolean hadLesson(LocalDate scheduledDay, LocalDate day) {
    Map.Entry<LocalDate, List<Integer>> last = inForce(scheduledDay);
    Map.Entry<LocalDate, List<Integer>> first = day.isBefore(scheduledDay) ? inForce(day) : last;
    if (first == null || last == null) {
      return false;
    }
    return versions.subMap(first.getKey(), true, last.getKey(), true).values().stream()
        .anyMatch(weekdays -> weekdays.contains(scheduledDay.getDayOfWeek().getValue()));
  }

  /** The Lesson as its change makes it. One moved back to its own day is an ordinary one again. */
  private static Lesson changedLesson(Change change) {
    LocalDate scheduledDay = change.scheduledDay();
    return new Lesson(
        change.day(),
        change.day().equals(scheduledDay) ? null : scheduledDay,
        scheduledDay == null ? change.id() : null,
        change.cancelled(),
        change.cancelled() && change.stillCounts());
  }

  /**
   * GLOSSARY "Due a Payment". The latest Lesson that isn't cancelled, today's or a past one,
   * decides: how many paid ones were left on its morning, and that no Payment is dated that day or
   * later. One before the end of a Break or before the Course was resumed no longer does.
   */
  private boolean isDue(int left, List<Lesson> next, List<Lesson> past) {
    if (course.finishedDay() != null || isInBreak(today)) {
      return false;
    }
    Optional<LocalDate> latestDay =
        Stream.concat(next.stream().filter(lesson -> lesson.day().equals(today)), past.stream())
            .filter(lesson -> !lesson.cancelled())
            .map(Lesson::day)
            .findFirst();
    if (latestDay.isEmpty()) {
      return false;
    }
    LocalDate latest = latestDay.get();
    boolean isBeforeResumed = course.resumedDay() != null && latest.isBefore(course.resumedDay());
    boolean isBeforeBreakEnd =
        course.breaks().stream()
            .anyMatch(days -> days.overBefore(today) && !latest.isAfter(days.lastDay()));
    boolean isPaidSince =
        course.payments().stream().anyMatch(payment -> !payment.paidDay().isBefore(latest));
    if (isBeforeResumed || isBeforeBreakEnd || isPaidSince) {
      return false;
    }
    long usedSince =
        past.stream()
            .filter(lesson -> !lesson.day().isBefore(latest) && lesson.usesUpOne())
            .count();
    return left + usedSince <= dueAtLeft(course.dueAt());
  }

  /** At how many paid Lessons left on a Lesson's morning a Payment is due, or fewer. */
  private static int dueAtLeft(Course.DueAt dueAt) {
    return switch (dueAt) {
      case FIRST_UNPAID -> 0;
      case LAST_PAID -> 1;
    };
  }
}
