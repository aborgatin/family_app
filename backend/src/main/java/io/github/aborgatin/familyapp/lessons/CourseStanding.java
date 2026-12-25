package io.github.aborgatin.familyapp.lessons;

import java.time.LocalDate;
import java.util.List;

/**
 * How a Course stands on a day (GLOSSARY "Lessons"): computed from its records, never stored
 * (ADR-0017).
 *
 * @param left paid Lessons left that morning; below zero is a debt
 * @param due whether it is due a Payment (GLOSSARY "Due a Payment")
 * @param next the Lessons whose day isn't over, that day's first: the nearest three, and after them
 *     every cancelled, moved or added one
 * @param past the Lessons whose day is over, newest first
 */
public record CourseStanding(int left, boolean due, List<Lesson> next, List<Lesson> past) {

  /** Whether a Lesson that isn't cancelled is on {@code day}, the standing's own or a later one. */
  boolean hasLessonOn(LocalDate day) {
    return next.stream().anyMatch(lesson -> lesson.day().equals(day) && !lesson.cancelled());
  }
}
