package io.github.aborgatin.familyapp.lessons;

import io.github.aborgatin.familyapp.error.FieldErrors;
import io.github.aborgatin.familyapp.family.ChildDeleted;
import io.github.aborgatin.familyapp.family.Children;
import io.github.aborgatin.familyapp.family.Person;
import io.github.aborgatin.familyapp.icon.IconSet;
import io.github.aborgatin.familyapp.sync.Operation;
import io.github.aborgatin.familyapp.sync.Outcome;
import io.github.aborgatin.familyapp.sync.SyncRow;
import io.github.aborgatin.familyapp.sync.SyncableTable;
import io.github.aborgatin.familyapp.time.InstallationTime;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import java.util.function.Supplier;
import org.springframework.context.event.EventListener;
import org.springframework.lang.Nullable;
import org.springframework.stereotype.Service;

/** The {@code course} table of the sync push and pull (spec #330, ticket #332). */
@Service
class CourseService implements SyncableTable {

  private static final int MOST_LESSONS = 100;
  private static final BigDecimal HIGHEST_SUM = BigDecimal.valueOf(1_000_000);

  private final CourseRepository courses;
  private final VisibleCourses visible;
  private final List<CourseTable<?>> tables;
  private final Children children;
  private final Clock clock;

  CourseService(
      CourseRepository courses,
      VisibleCourses visible,
      List<CourseTable<?>> tables,
      Children children,
      Clock clock) {
    this.courses = courses;
    this.visible = visible;
    this.tables = tables;
    this.children = children;
    this.clock = clock;
  }

  @Override
  public String name() {
    return "course";
  }

  /**
   * An upsert of an unknown id creates a Course of the person it carries (exactly one of {@code
   * memberId}, the pusher's own, and {@code childId}); {@code name}, {@code icon}, {@code
   * iconColor}, {@code packageLessons} and {@code firstDay} are required. {@code packageSum}
   * (none), {@code packageCurrency} ({@code EUR}), {@code alreadyPaid} (0) and {@code dueAt}
   * ({@code FIRST_UNPAID}) have defaults. An upsert of a known one changes the fields it carries;
   * its person and first day never change. Limits: 1–100 Lessons in a Package, −100–100 already
   * paid, a sum above 0 and up to 1 000 000 with two decimals, a first day no later than tomorrow
   * (a device in another time zone; one that was offline may name any past day). A delete deletes
   * it with everything that belongs to it ({@link CourseTable}). Delete wins. Another Member's own
   * Course is {@code lessons.not_found}.
   */
  @Override
  public Outcome apply(Operation operation) {
    Optional<Course> existing = courses.findById(operation.id());
    if (existing.isPresent() && visible.find(operation.id(), operation.memberId()).isEmpty()) {
      throw VisibleCourses.notFound("courseId", operation.id());
    }
    return Outcome.deleteWins(operation, existing, this::upsert, this::delete);
  }

  private Outcome upsert(Operation operation, Optional<Course> existing) {
    return existing.map(course -> edit(operation, course)).orElseGet(() -> create(operation));
  }

  private Outcome create(Operation operation) {
    FieldErrors errors = new FieldErrors();
    Person person = Person.of(errors, operation.text("memberId"), operation.text("childId"));
    Course.Details details = details(operation, null, errors);
    LocalDate firstDay =
        errors.requiredParsed("firstDay", operation.text("firstDay"), LocalDate::parse);
    if (firstDay != null && firstDay.isAfter(InstallationTime.today(clock).plusDays(1))) {
      errors.add("firstDay", FieldErrors.VALUE_INVALID);
    }
    errors.throwIfAny();
    if (!person.visibleTo(operation.memberId())) {
      throw VisibleCourses.notFound("courseId", operation.id());
    }
    UUID childId = person.childId();
    if (childId != null && !children.known(childId)) {
      throw Children.notFound(childId);
    }
    Course course = new Course(operation.id(), person, firstDay);
    course.change(details);
    if (childId != null && !children.present(childId)) {
      // The Child was deleted meanwhile: delete wins. Kept as deleted, so what was pushed with it
      // (its schedule) is ignored too, not lessons.not_found.
      course.markDeleted();
      courses.saveAndFlush(course);
      return Outcome.IGNORED;
    }
    courses.saveAndFlush(course);
    return Outcome.APPLIED;
  }

  private Outcome edit(Operation operation, Course course) {
    fixed(operation, "memberId", operation::uuid, course.person().memberId());
    fixed(operation, "childId", operation::uuid, course.person().childId());
    fixed(operation, "firstDay", operation::text, course.firstDay().toString());
    FieldErrors errors = new FieldErrors();
    Course.Details details = details(operation, course.details(), errors);
    errors.throwIfAny();
    course.change(details);
    courses.saveAndFlush(course);
    return Outcome.APPLIED;
  }

  private static <T> void fixed(
      Operation operation, String field, Function<String, T> read, @Nullable T stored) {
    operation.fixed(field, read, stored, () -> FieldErrors.of(field, FieldErrors.VALUE_INVALID));
  }

  /**
   * What the upsert makes of the Course: each field it carries, checked, the others as {@code kept}
   * or, for a new Course ({@code null}), by default. Only to be used when {@code errors} has none.
   */
  @Nullable
  private static Course.Details details(
      Operation operation, @Nullable Course.Details kept, FieldErrors errors) {
    boolean isNew = kept == null;
    String name =
        isNew || operation.has("name")
            ? required("name", operation.trimmedText("name"), errors)
            : kept.name();
    String icon =
        isNew || operation.has("icon")
            ? required(
                "icon",
                IconSet.picture("icon", operation.text("icon"), "course.icon_invalid"),
                errors)
            : kept.icon();
    String iconColor =
        isNew || operation.has("iconColor")
            ? required(
                "iconColor",
                IconSet.color(
                    "iconColor", operation.text("iconColor"), "course.icon_color_invalid"),
                errors)
            : kept.iconColor();
    Integer packageLessons =
        isNew || operation.has("packageLessons")
            ? wholeNumber("packageLessons", operation, 1, errors)
            : Integer.valueOf(kept.packageLessons());
    BigDecimal packageSum =
        operation.has("packageSum") ? sum("packageSum", operation, errors) : keptSum(kept);
    Course.Currency currency =
        operation.has("packageCurrency")
            ? errors.requiredChoice(
                "packageCurrency", operation.text("packageCurrency"), Course.Currency.values())
            : orDefault(kept, Course.Details::packageCurrency, () -> Course.Currency.EUR);
    Integer alreadyPaid =
        operation.has("alreadyPaid")
            ? wholeNumber("alreadyPaid", operation, -MOST_LESSONS, errors)
            : orDefault(kept, Course.Details::alreadyPaid, () -> 0);
    Course.DueAt dueAt =
        operation.has("dueAt")
            ? errors.requiredChoice("dueAt", operation.text("dueAt"), Course.DueAt.values())
            : orDefault(kept, Course.Details::dueAt, () -> Course.DueAt.FIRST_UNPAID);
    if (packageLessons == null || alreadyPaid == null) {
      return null;
    }
    return new Course.Details(
        name, icon, iconColor, packageLessons, packageSum, currency, alreadyPaid, dueAt);
  }

  private static <T> T orDefault(
      @Nullable Course.Details kept, Function<Course.Details, T> keep, Supplier<T> byDefault) {
    return kept == null ? byDefault.get() : keep.apply(kept);
  }

  @Nullable
  private static BigDecimal keptSum(@Nullable Course.Details kept) {
    return kept == null ? null : kept.packageSum();
  }

  @Nullable
  private static String required(String field, @Nullable String value, FieldErrors errors) {
    if (value == null) {
      errors.add(field, FieldErrors.REQUIRED);
    }
    return value;
  }

  /** A whole number of Lessons, {@code least} to 100. */
  @Nullable
  private static Integer wholeNumber(
      String field, Operation operation, int least, FieldErrors errors) {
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
  private static BigDecimal sum(String field, Operation operation, FieldErrors errors) {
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

  private Outcome delete(Course course) {
    course.markDeleted();
    courses.saveAndFlush(course);
    tables.forEach(table -> table.deleteAllOf(course.id()));
    return Outcome.APPLIED;
  }

  /**
   * A deleted Child takes their Courses, in the push operation that deletes the Child (which holds
   * the Family lock).
   */
  @EventListener
  void onChildDeleted(ChildDeleted event) {
    courses.findByChildIdAndDeletedFalse(event.childId()).forEach(this::delete);
  }

  /** Only the Courses the Member sees: the others are left out, not even tombstoned. */
  @Override
  public List<SyncRow> changesSince(long version, UUID memberId) {
    return SyncRow.changes(
        courses.findByVersionGreaterThan(version).stream()
            .filter(course -> course.person().visibleTo(memberId))
            .toList(),
        (course, fields) -> {
          Course.Details details = course.details();
          LocalDate finishedDay = course.finishedDay();
          fields.put("memberId", course.person().memberId());
          fields.put("childId", course.person().childId());
          fields.put("name", details.name());
          fields.put("icon", details.icon());
          fields.put("iconColor", details.iconColor());
          fields.put("packageLessons", details.packageLessons());
          fields.put("packageSum", details.packageSum());
          fields.put("packageCurrency", details.packageCurrency().name());
          fields.put("alreadyPaid", details.alreadyPaid());
          fields.put("firstDay", course.firstDay().toString());
          fields.put("dueAt", details.dueAt().name());
          fields.put("finishedDay", finishedDay == null ? null : finishedDay.toString());
        });
  }
}
