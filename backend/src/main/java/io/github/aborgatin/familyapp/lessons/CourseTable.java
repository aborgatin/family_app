package io.github.aborgatin.familyapp.lessons;

import io.github.aborgatin.familyapp.error.FieldErrors;
import io.github.aborgatin.familyapp.sync.Operation;
import io.github.aborgatin.familyapp.sync.Outcome;
import io.github.aborgatin.familyapp.sync.SyncRow;
import io.github.aborgatin.familyapp.sync.SyncableTable;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * A syncable table whose rows belong to a Course: the one place of what they all share. A Member
 * who doesn't see the Course gets none of its rows in a pull, and an operation on one, or adding
 * one, is {@code lessons.not_found}; the rows are deleted with their Course ({@link #deleteAllOf}),
 * and once it is deleted every operation on them is ignored. A row never changes its Course.
 *
 * <p>A new table is a bean of a subclass: {@link CourseService} finds it.
 */
abstract class CourseTable<R extends CourseRow> implements SyncableTable {

  private final CourseRowRepository<R> rows;
  private final VisibleCourses courses;

  CourseTable(CourseRowRepository<R> rows, VisibleCourses courses) {
    this.rows = rows;
    this.courses = courses;
  }

  @Override
  public final Outcome apply(Operation operation) {
    Optional<R> existing = rows.findById(operation.id());
    if (existing.isEmpty() && operation.type() == Operation.Type.DELETE) {
      return Outcome.IGNORED;
    }
    Course course =
        existing.map(row -> courseOf(row, operation)).orElseGet(() -> courseNamedBy(operation));
    return course.deleted() ? Outcome.IGNORED : apply(operation, course, existing);
  }

  private Course courseOf(R row, Operation operation) {
    Course course =
        courses
            .find(row.courseId(), operation.memberId())
            .orElseThrow(() -> VisibleCourses.notFound("id", operation.id()));
    operation.fixed(
        "courseId",
        operation::uuid,
        row.courseId(),
        () -> FieldErrors.of("courseId", FieldErrors.VALUE_INVALID));
    return course;
  }

  private Course courseNamedBy(Operation operation) {
    FieldErrors errors = new FieldErrors();
    UUID courseId = errors.requiredUuid("courseId", operation.text("courseId"));
    errors.throwIfAny();
    return courses
        .find(courseId, operation.memberId())
        .orElseThrow(() -> VisibleCourses.notFound("courseId", courseId));
  }

  /**
   * Applies the operation on a row of {@code course}, which the pushing Member sees and which isn't
   * deleted: by {@link Outcome#deleteWins}, or {@link Outcome#upsertRestores} for name-based ids.
   */
  abstract Outcome apply(Operation operation, Course course, Optional<R> existing);

  /** Puts what the client stores of the row, all but its {@code courseId}. */
  abstract void putFields(R row, Map<String, Object> fields);

  final Outcome save(R row) {
    rows.saveAndFlush(row);
    return Outcome.APPLIED;
  }

  final Outcome delete(R row) {
    row.markDeleted();
    return save(row);
  }

  /** Soft-deletes the Course's rows: called when the Course is deleted, in the same operation. */
  final void deleteAllOf(UUID courseId) {
    rows.findByCourseIdAndDeletedFalse(courseId).forEach(this::delete);
  }

  /** Only the rows of Courses the Member sees: the others are left out, not even tombstoned. */
  @Override
  public final List<SyncRow> changesSince(long version, UUID memberId) {
    List<R> changed = rows.findByVersionGreaterThan(version);
    Set<UUID> visible =
        courses.among(
            changed.stream().map(CourseRow::courseId).collect(Collectors.toSet()), memberId);
    return SyncRow.changes(
        changed.stream().filter(row -> visible.contains(row.courseId())).toList(),
        (row, fields) -> {
          fields.put("courseId", row.courseId());
          putFields(row, fields);
        });
  }
}
