package io.github.aborgatin.familyapp.goals;

import io.github.aborgatin.familyapp.sync.SyncedRecord;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;
import org.hibernate.annotations.Generated;
import org.hibernate.generator.EventType;

/**
 * A Check-in (GLOSSARY): a Habit done on one day, as written. Unchecking deletes it, checking in
 * again restores it. Syncable (S1); {@code version} and {@code updatedAt} are set by the database
 * trigger.
 */
@Entity
@Table(name = "check_in")
class CheckIn implements SyncedRecord {

  @Id private UUID id;

  @Column(nullable = false)
  private UUID memberId;

  @Column(nullable = false)
  private UUID habitId;

  @Column(nullable = false)
  private LocalDate day;

  @Generated(event = {EventType.INSERT, EventType.UPDATE})
  @Column(insertable = false, updatable = false)
  private long version;

  @Generated(event = {EventType.INSERT, EventType.UPDATE})
  @Column(insertable = false, updatable = false)
  private Instant updatedAt;

  @Column(nullable = false)
  private boolean deleted;

  protected CheckIn() {}

  CheckIn(UUID id, Owner owner, UUID habitId, LocalDate day) {
    this.id = id;
    this.memberId = owner.memberId();
    this.habitId = habitId;
    this.day = day;
  }

  /** Checks it in again after it was unchecked. */
  void restore() {
    this.deleted = false;
  }

  void markDeleted() {
    this.deleted = true;
  }

  @Override
  public UUID id() {
    return id;
  }

  Owner owner() {
    return new Owner(memberId);
  }

  UUID habitId() {
    return habitId;
  }

  LocalDate day() {
    return day;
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
