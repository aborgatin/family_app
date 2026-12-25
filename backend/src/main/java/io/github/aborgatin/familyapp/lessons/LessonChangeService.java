package io.github.aborgatin.familyapp.lessons;

import io.github.aborgatin.familyapp.error.FieldErrors;
import io.github.aborgatin.familyapp.sync.Operation;
import io.github.aborgatin.familyapp.sync.Outcome;
import io.github.aborgatin.familyapp.time.InstallationTime;
import java.time.Clock;
import java.time.LocalDate;
import java.util.Map;
import java.util.Optional;
import org.springframework.lang.Nullable;
import org.springframework.stereotype.Service;

/**
 * The {@code lesson_change} table of the sync push and pull (spec #330, ticket #335): the
 * cancelled, moved and added Lessons of a Course.
 */
@Service
class LessonChangeService extends CourseTable<LessonChange> {

  private final Clock clock;

  LessonChangeService(LessonChangeRepository changes, VisibleCourses courses, Clock clock) {
    super(changes, courses);
    this.clock = clock;
  }

  @Override
  public String name() {
    return "lesson_change";
  }

  /**
   * An upsert of an unknown id changes the Lesson of {@code scheduledDay}, whose id must be the one
   * of its Course and day ({@link LessonChange#idOf}), or adds a Lesson when that is {@code null}
   * or absent. {@code day}, the one the Lesson is on, is required; {@code cancelled} and {@code
   * stillCounts} are {@code false} unless said, the second always for a Lesson that isn't
   * cancelled. An upsert of a known one changes the fields it carries, never the scheduled day.
   *
   * <p>A Lesson is added or moved to a day from the Course's first one to a year ahead, with a
   * day's leeway for a device in another time zone; the day it already has, or has by the schedule,
   * is always accepted. Whether the schedule has a Lesson on the scheduled day isn't checked: such
   * a change is ignored where Lessons are computed.
   *
   * <p>Deleting a change to a scheduled Lesson undoes it, and it can be made again, its id being
   * name-based; an added Lesson is delete-wins.
   */
  @Override
  Outcome apply(Operation operation, Course course, Optional<LessonChange> existing) {
    Outcome.Upsert<LessonChange> upsert = (written, change) -> upsert(written, course, change);
    return existing.isPresent() && existing.get().scheduledDay() == null
        ? Outcome.deleteWins(operation, existing, upsert, this::delete)
        : Outcome.upsertRestores(operation, existing, upsert, this::delete);
  }

  private Outcome upsert(Operation operation, Course course, Optional<LessonChange> existing) {
    FieldErrors errors = new FieldErrors();
    LessonChange change =
        existing
            .map(found -> sameLesson(operation, found))
            .orElseGet(() -> create(operation, course, errors));
    LessonChange.Details kept = existing.map(LessonChange::details).orElse(null);
    LocalDate day =
        kept == null || operation.has("day")
            ? day(operation, course, change.scheduledDay(), kept, errors)
            : kept.day();
    boolean cancelled = flag(operation, "cancelled", kept != null && kept.cancelled());
    boolean stillCounts = flag(operation, "stillCounts", kept != null && kept.stillCounts());
    errors.throwIfAny();
    change.write(new LessonChange.Details(day, cancelled, stillCounts));
    return save(change);
  }

  private static LessonChange sameLesson(Operation operation, LessonChange change) {
    LocalDate scheduledDay = change.scheduledDay();
    operation.fixed(
        "scheduledDay",
        operation::text,
        scheduledDay == null ? null : scheduledDay.toString(),
        () -> FieldErrors.of("scheduledDay", FieldErrors.VALUE_INVALID));
    return change;
  }

  private LessonChange create(Operation operation, Course course, FieldErrors errors) {
    LocalDate scheduledDay =
        errors.parsed("scheduledDay", operation.text("scheduledDay"), LocalDate::parse);
    if (scheduledDay != null) {
      // A schedule applies from at most a year ahead: no Lesson of it to change is two years away.
      LocalDate latest = InstallationTime.today(clock).plusYears(2);
      if (scheduledDay.isBefore(course.firstDay()) || scheduledDay.isAfter(latest)) {
        errors.add("scheduledDay", FieldErrors.VALUE_INVALID);
      } else if (!LessonChange.idOf(course.id(), scheduledDay).equals(operation.id())) {
        errors.add("id", FieldErrors.VALUE_INVALID);
      }
    }
    return new LessonChange(operation.id(), course.id(), scheduledDay);
  }

  /** Only to be used when {@code errors} has none. */
  @Nullable
  private LocalDate day(
      Operation operation,
      Course course,
      @Nullable LocalDate scheduledDay,
      @Nullable LessonChange.Details kept,
      FieldErrors errors) {
    LocalDate day = errors.requiredParsed("day", operation.text("day"), LocalDate::parse);
    if (day == null || day.equals(scheduledDay) || (kept != null && day.equals(kept.day()))) {
      return day;
    }
    LocalDate latest = InstallationTime.today(clock).plusYears(1).plusDays(1);
    if (day.isBefore(course.firstDay()) || day.isAfter(latest)) {
      errors.add("day", FieldErrors.VALUE_INVALID);
    }
    return day;
  }

  private static boolean flag(Operation operation, String field, boolean otherwise) {
    Boolean value = operation.optionalNonNull(field, operation::bool);
    return value == null ? otherwise : value;
  }

  @Override
  void putFields(LessonChange change, Map<String, Object> fields) {
    LocalDate scheduledDay = change.scheduledDay();
    LessonChange.Details details = change.details();
    fields.put("scheduledDay", scheduledDay == null ? null : scheduledDay.toString());
    fields.put("day", details.day().toString());
    fields.put("cancelled", details.cancelled());
    fields.put("stillCounts", details.stillCounts());
  }
}
