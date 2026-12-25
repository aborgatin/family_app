package io.github.aborgatin.familyapp.lessons;

import io.github.aborgatin.familyapp.sync.NameBasedId;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import org.hibernate.annotations.Generated;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.generator.EventType;
import org.hibernate.type.SqlTypes;

/**
 * A version of a Course's weekly schedule (ADR-0017): its weekdays, ISO numbers in order (1 is
 * Monday), maybe none, from the day it applies from until the next version's. Syncable (S1); {@code
 * version} and {@code updatedAt} are set by the database trigger. Its Course and day never change.
 */
@Entity
@Table(name = "course_schedule")
class CourseSchedule implements CourseRow {

  @Id private UUID id;

  @Column(nullable = false)
  private UUID courseId;

  @Column(nullable = false)
  private LocalDate appliesFrom;

  @JdbcTypeCode(SqlTypes.JSON)
  @Column(nullable = false)
  private List<Integer> weekdays = List.of();

  @Generated(event = {EventType.INSERT, EventType.UPDATE})
  @Column(insertable = false, updatable = false)
  private long version;

  @Generated(event = {EventType.INSERT, EventType.UPDATE})
  @Column(insertable = false, updatable = false)
  private Instant updatedAt;

  @Column(nullable = false)
  private boolean deleted;

  protected CourseSchedule() {}

  CourseSchedule(UUID courseId, LocalDate appliesFrom) {
    this.id = idOf(courseId, appliesFrom);
    this.courseId = courseId;
    this.appliesFrom = appliesFrom;
  }

  /**
   * The id every device gives the version ({@code courseRows.ts}): the day ({@code YYYY-MM-DD}) in
   * its Course's id, so two devices writing the same day write one row (sync.md "Client UUIDs").
   */
  static UUID idOf(UUID courseId, LocalDate appliesFrom) {
    return NameBasedId.of(courseId, appliesFrom.toString());
  }

  /** Sets the weekdays; a deleted version comes back with them. */
  void write(List<Integer> weekdays) {
    this.weekdays = List.copyOf(weekdays);
    this.deleted = false;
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

  LocalDate appliesFrom() {
    return appliesFrom;
  }

  List<Integer> weekdays() {
    return weekdays;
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
