package io.github.aborgatin.familyapp.lessons;

import io.github.aborgatin.familyapp.sync.NameBasedId;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;
import org.hibernate.annotations.Generated;
import org.hibernate.generator.EventType;
import org.springframework.lang.Nullable;

/**
 * What differs from a Course's schedule in one Lesson (ADR-0017): a scheduled one cancelled or
 * moved, or one added outside the schedule. Syncable (S1); {@code version} and {@code updatedAt}
 * are set by the database trigger. Its Course and scheduled day never change.
 */
@Entity
@Table(name = "lesson_change")
class LessonChange implements CourseRow {

  /**
   * What the Members write of a change: the day the Lesson is on now, and whether it is cancelled.
   * Only a cancelled one is said to still count.
   */
  record Details(LocalDate day, boolean cancelled, boolean stillCounts) {
    Details {
      stillCounts = cancelled && stillCounts;
    }
  }

  @Id private UUID id;

  @Column(nullable = false)
  private UUID courseId;

  @Nullable private LocalDate scheduledDay;

  @Column(nullable = false)
  private LocalDate day;

  @Column(nullable = false)
  private boolean cancelled;

  @Column(nullable = false)
  private boolean stillCounts;

  @Generated(event = {EventType.INSERT, EventType.UPDATE})
  @Column(insertable = false, updatable = false)
  private long version;

  @Generated(event = {EventType.INSERT, EventType.UPDATE})
  @Column(insertable = false, updatable = false)
  private Instant updatedAt;

  @Column(nullable = false)
  private boolean deleted;

  protected LessonChange() {}

  /** Of the Lesson of {@code scheduledDay}, or of an added one ({@code null}). */
  LessonChange(UUID id, UUID courseId, @Nullable LocalDate scheduledDay) {
    this.id = id;
    this.courseId = courseId;
    this.scheduledDay = scheduledDay;
  }

  /**
   * The id every device gives the change to a scheduled Lesson ({@code courseRows.ts}): the day
   * ({@code YYYY-MM-DD}) in its Course's id, so two devices changing the same Lesson write one row
   * (sync.md "Client UUIDs").
   */
  static UUID idOf(UUID courseId, LocalDate scheduledDay) {
    return NameBasedId.of(courseId, scheduledDay.toString());
  }

  /** Sets what the Members write; a deleted change comes back with it. */
  void write(Details details) {
    day = details.day();
    cancelled = details.cancelled();
    stillCounts = details.stillCounts();
    deleted = false;
  }

  @Override
  public void markDeleted() {
    this.deleted = true;
  }

  @Override
  public UUID id() {
    return id;
  }

  @Override
  public UUID courseId() {
    return courseId;
  }

  /** The day of the schedule whose Lesson it changes; {@code null} for an added Lesson. */
  @Nullable
  LocalDate scheduledDay() {
    return scheduledDay;
  }

  Details details() {
    return new Details(day, cancelled, stillCounts);
  }

  @Override
  public long version() {
    return version;
  }

  @Override
  public boolean deleted() {
    return deleted;
  }
}
