package io.github.aborgatin.familyapp.lessons;

import io.github.aborgatin.familyapp.error.ApiException;
import io.github.aborgatin.familyapp.error.FieldErrors;
import io.github.aborgatin.familyapp.sync.Operation;
import io.github.aborgatin.familyapp.sync.Outcome;
import io.github.aborgatin.familyapp.time.InstallationTime;
import java.time.Clock;
import java.time.LocalDate;
import java.util.Map;
import java.util.Optional;
import org.springframework.http.HttpStatus;
import org.springframework.lang.Nullable;
import org.springframework.stereotype.Service;

/**
 * The {@code course_break} table of the sync push and pull (spec #330, ticket #337): the Breaks of
 * a Course, the ended ones too.
 */
@Service
class CourseBreakService extends CourseTable<CourseBreak> {

  private final CourseBreakRepository breaks;
  private final Clock clock;

  CourseBreakService(CourseBreakRepository breaks, VisibleCourses courses, Clock clock) {
    super(breaks, courses);
    this.breaks = breaks;
    this.clock = clock;
  }

  @Override
  public String name() {
    return "course_break";
  }

  /**
   * An upsert of an unknown id adds a Break: {@code firstDay} is required, {@code lastDay} {@code
   * null} or absent while its end isn't known. An upsert of a known one changes the fields it
   * carries. Both days are from the Course's first one to a year ahead, with a day's leeway for a
   * device in another time zone, the last not before the first. Delete wins.
   *
   * <p>A Course has one Break that isn't over at a time: another is {@code course_break.exists}.
   * One whose last day is today counts as over, as it may be on a device a day ahead.
   */
  @Override
  Outcome apply(Operation operation, Course course, Optional<CourseBreak> existing) {
    return Outcome.deleteWins(
        operation, existing, (upsert, found) -> upsert(upsert, course, found), this::delete);
  }

  private Outcome upsert(Operation operation, Course course, Optional<CourseBreak> existing) {
    CourseBreak written = existing.orElseGet(() -> new CourseBreak(operation.id(), course.id()));
    CourseBreak.Days days = days(operation, course, existing.map(CourseBreak::days).orElse(null));
    LocalDate tomorrow = InstallationTime.today(clock).plusDays(1);
    if (!days.overBefore(tomorrow)
        && breaks.findByCourseIdAndDeletedFalse(course.id()).stream()
            .anyMatch(
                other -> !other.id().equals(written.id()) && !other.days().overBefore(tomorrow))) {
      throw new ApiException(HttpStatus.CONFLICT, "course_break.exists");
    }
    written.write(days);
    return save(written);
  }

  private CourseBreak.Days days(
      Operation operation, Course course, @Nullable CourseBreak.Days kept) {
    FieldErrors errors = new FieldErrors();
    LocalDate firstDay =
        kept == null || operation.has("firstDay")
            ? errors.requiredParsed("firstDay", operation.text("firstDay"), LocalDate::parse)
            : kept.firstDay();
    LocalDate lastDay =
        kept == null || operation.has("lastDay")
            ? errors.date("lastDay", operation.text("lastDay"))
            : kept.lastDay();
    LocalDate latest = InstallationTime.today(clock).plusYears(1).plusDays(1);
    if (firstDay != null && (firstDay.isBefore(course.firstDay()) || firstDay.isAfter(latest))) {
      errors.add("firstDay", FieldErrors.VALUE_INVALID);
    }
    if (firstDay != null
        && lastDay != null
        && (lastDay.isBefore(firstDay) || lastDay.isAfter(latest))) {
      errors.add("lastDay", FieldErrors.VALUE_INVALID);
    }
    errors.throwIfAny();
    return new CourseBreak.Days(firstDay, lastDay);
  }

  @Override
  void putFields(CourseBreak row, Map<String, Object> fields) {
    LocalDate lastDay = row.days().lastDay();
    fields.put("firstDay", row.days().firstDay().toString());
    fields.put("lastDay", lastDay == null ? null : lastDay.toString());
  }
}
