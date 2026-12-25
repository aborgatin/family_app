package io.github.aborgatin.familyapp.lessons;

import io.github.aborgatin.familyapp.error.FieldErrors;
import io.github.aborgatin.familyapp.sync.Operation;
import io.github.aborgatin.familyapp.sync.Outcome;
import io.github.aborgatin.familyapp.time.InstallationTime;
import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.lang.Nullable;
import org.springframework.stereotype.Service;

/**
 * The {@code course_schedule} table of the sync push and pull (spec #330, ticket #332): the
 * versions of a Course's weekly schedule, one per Course and day.
 */
@Service
class CourseScheduleService extends CourseTable<CourseSchedule> {

  private final Clock clock;

  CourseScheduleService(CourseScheduleRepository versions, VisibleCourses courses, Clock clock) {
    super(versions, courses);
    this.clock = clock;
  }

  @Override
  public String name() {
    return "course_schedule";
  }

  /**
   * An upsert of an unknown id adds a version to the Course it names ({@code appliesFrom} and
   * {@code weekdays} required): its id must be the one of its Course and day ({@link
   * CourseSchedule#idOf}), the day from the Course's first one to a year ahead, with a day's leeway
   * for a device in another time zone. How far back is only bounded by the first day: a version
   * written offline may arrive late. An upsert of a known one changes its weekdays, and brings a
   * deleted one back (not delete-wins, its id being name-based). {@code weekdays} is a list of ISO
   * numbers 1–7, maybe empty, stored in order, each once.
   */
  @Override
  Outcome apply(Operation operation, Course course, Optional<CourseSchedule> existing) {
    return Outcome.upsertRestores(
        operation, existing, (upsert, version) -> upsert(upsert, course, version), this::delete);
  }

  private Outcome upsert(Operation operation, Course course, Optional<CourseSchedule> existing) {
    FieldErrors errors = new FieldErrors();
    CourseSchedule version =
        existing
            .map(found -> sameDay(operation, found, errors))
            .orElseGet(() -> create(operation, course, errors));
    List<Integer> weekdays = weekdays(operation.fields().get("weekdays"));
    if (weekdays == null) {
      errors.add("weekdays", FieldErrors.VALUE_INVALID);
    }
    errors.throwIfAny();
    version.write(weekdays);
    return save(version);
  }

  private static CourseSchedule sameDay(
      Operation operation, CourseSchedule version, FieldErrors errors) {
    if (operation.has("appliesFrom")
        && !version.appliesFrom().toString().equals(operation.text("appliesFrom"))) {
      errors.add("appliesFrom", FieldErrors.VALUE_INVALID);
    }
    return version;
  }

  @Nullable
  private CourseSchedule create(Operation operation, Course course, FieldErrors errors) {
    LocalDate day =
        errors.requiredParsed("appliesFrom", operation.text("appliesFrom"), LocalDate::parse);
    if (day == null) {
      return null;
    }
    LocalDate latest = InstallationTime.today(clock).plusYears(1).plusDays(1);
    if (day.isBefore(course.firstDay()) || day.isAfter(latest)) {
      errors.add("appliesFrom", FieldErrors.VALUE_INVALID);
    }
    CourseSchedule version = new CourseSchedule(course.id(), day);
    if (!version.id().equals(operation.id())) {
      errors.add("id", FieldErrors.VALUE_INVALID);
    }
    return version;
  }

  /** The weekdays as pushed, in order, each once; {@code null} when it isn't a list of them. */
  @Nullable
  private static List<Integer> weekdays(@Nullable Object value) {
    if (!(value instanceof List<?> list)
        || !list.stream()
            .allMatch(day -> day instanceof Integer number && number >= 1 && number <= 7)) {
      return null;
    }
    return list.stream().map(Integer.class::cast).distinct().sorted().toList();
  }

  @Override
  void putFields(CourseSchedule version, Map<String, Object> fields) {
    fields.put("appliesFrom", version.appliesFrom().toString());
    fields.put("weekdays", version.weekdays());
  }
}
