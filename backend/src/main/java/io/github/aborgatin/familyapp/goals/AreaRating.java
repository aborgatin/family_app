package io.github.aborgatin.familyapp.goals;

import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.time.YearMonth;
import java.util.UUID;
import org.hibernate.annotations.Generated;
import org.hibernate.generator.EventType;

/**
 * An Area rating (GLOSSARY): a Member's 1–10 for one Life area in one calendar month (stored {@code
 * YYYY-MM}). Syncable (S1); {@code version} and {@code updatedAt} are set by the database trigger.
 */
@Entity
@Table(name = "area_rating")
class AreaRating implements OwnedRow {

  @Id private UUID id;

  @Column(nullable = false)
  private UUID memberId;

  @Column(nullable = false)
  private UUID lifeAreaId;

  @Column(nullable = false)
  @Convert(converter = YearMonthConverter.class)
  private YearMonth month;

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

  AreaRating(UUID id, Owner owner, UUID lifeAreaId, YearMonth month, int value) {
    this.id = id;
    this.memberId = owner.memberId();
    this.lifeAreaId = lifeAreaId;
    this.month = month;
    this.value = value;
  }

  /** Sets the value, restoring the rating if it was taken back. */
  void rate(int value) {
    this.value = value;
    this.deleted = false;
  }

  void markDeleted() {
    this.deleted = true;
  }

  @Override
  public UUID id() {
    return id;
  }

  @Override
  public Owner owner() {
    return new Owner(memberId);
  }

  UUID lifeAreaId() {
    return lifeAreaId;
  }

  YearMonth month() {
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
