package io.github.aborgatin.familyapp.goals;

import io.github.aborgatin.familyapp.sync.SyncedRecord;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import org.hibernate.annotations.Generated;
import org.hibernate.generator.EventType;

/**
 * An Area rating (GLOSSARY): a Member's 1–10 for one Life area in one calendar month ({@code
 * YYYY-MM}, as written). Syncable (S1); {@code version} and {@code updatedAt} are set by the
 * database trigger.
 */
@Entity
@Table(name = "area_rating")
class AreaRating implements SyncedRecord {

  @Id private UUID id;

  @Column(nullable = false)
  private UUID memberId;

  @Column(nullable = false)
  private UUID lifeAreaId;

  @Column(nullable = false)
  private String month;

  @Column(nullable = false)
  private int value;

  @Generated(event = {EventType.INSERT, EventType.UPDATE})
  @Column(insertable = false, updatable = false)
  private long version;

  @Generated(event = {EventType.INSERT, EventType.UPDATE})
  @Column(insertable = false, updatable = false)
  private Instant updatedAt;

  @Column(nullable = false)
  private boolean deleted;

  protected AreaRating() {}

  AreaRating(UUID id, Owner owner, UUID lifeAreaId, String month, int value) {
    this.id = id;
    this.memberId = owner.memberId();
    this.lifeAreaId = lifeAreaId;
    this.month = month;
    this.value = value;
  }

  void rate(int value) {
    this.value = value;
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

  UUID lifeAreaId() {
    return lifeAreaId;
  }

  String month() {
    return month;
  }

  int value() {
    return value;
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
