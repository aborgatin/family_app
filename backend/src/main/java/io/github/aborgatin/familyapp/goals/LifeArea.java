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
import org.springframework.lang.Nullable;

/**
 * A Life area (GLOSSARY): one part of a Member's life on their wheel, with a name, an optional
 * Anchor and a position. Syncable (S1); {@code version} and {@code updatedAt} are set by the
 * database trigger.
 */
@Entity
@Table(name = "life_area")
class LifeArea implements SyncedRecord {

  @Id private UUID id;

  @Column(nullable = false)
  private UUID memberId;

  @Column(nullable = false)
  private String name;

  @Nullable private String anchor;

  @Column(nullable = false)
  private double position;

  @Generated(event = {EventType.INSERT, EventType.UPDATE})
  @Column(insertable = false, updatable = false)
  private long version;

  @Generated(event = {EventType.INSERT, EventType.UPDATE})
  @Column(insertable = false, updatable = false)
  private Instant updatedAt;

  @Column(nullable = false)
  private boolean deleted;

  protected LifeArea() {}

  LifeArea(UUID id, Owner owner, String name, @Nullable String anchor, double position) {
    this.id = id;
    this.memberId = owner.memberId();
    this.name = name;
    this.anchor = anchor;
    this.position = position;
  }

  void rename(String name) {
    this.name = name;
  }

  void anchorTo(@Nullable String anchor) {
    this.anchor = anchor;
  }

  void moveTo(double position) {
    this.position = position;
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

  String name() {
    return name;
  }

  @Nullable
  String anchor() {
    return anchor;
  }

  double position() {
    return position;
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
