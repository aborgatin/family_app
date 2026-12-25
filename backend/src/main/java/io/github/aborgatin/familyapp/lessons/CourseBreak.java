package io.github.aborgatin.familyapp.lessons;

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
 * A Break of a Course (GLOSSARY): days without Lessons from its schedule. Syncable (S1): the client
 * generates the id (S3); {@code version} and {@code updatedAt} are set by the database trigger. Its
 * Course never changes.
 */
@Entity
@Table(name = "course_break")
class CourseBreak implements CourseRow {

  /** Its first and last day, both included; {@code lastDay} is {@code null} while not known. */
  record Days(LocalDate firstDay, @Nullable LocalDate lastDay) {

    /** Whether its last day is before {@code day}. */
    boolean overBefore(LocalDate day) {
      return lastDay != null && lastDay.isBefore(day);
    }

    /** Whether {@code day} is one of its days. */
    boolean has(LocalDate day) {
      return !day.isBefore(firstDay) && (lastDay == null || !day.isAfter(lastDay));
    }
  }

  @Id private UUID id;

  @Column(nullable = false)
  private UUID courseId;

  @Column(nullable = false)
  private LocalDate firstDay;

  @Nullable private LocalDate lastDay;

  @Generated(event = {EventType.INSERT, EventType.UPDATE})
  @Column(insertable = false, updatable = false)
  private long version;

  @Generated(event = {EventType.INSERT, EventType.UPDATE})
  @Column(insertable = false, updatable = false)
  private Instant updatedAt;

  @Column(nullable = false)
  private boolean deleted;

  protected CourseBreak() {}

  CourseBreak(UUID id, UUID courseId) {
    this.id = id;
    this.courseId = courseId;
  }

  void write(Days days) {
    firstDay = days.firstDay();
    lastDay = days.lastDay();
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

  Days days() {
    return new Days(firstDay, lastDay);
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
