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
 * A Member's Goals switch (GLOSSARY «Цели и сферы»): created the first time they turn it on, then
 * only switched. Syncable (S1), written only by the server; {@code version} and {@code updatedAt}
 * are set by the database trigger.
 */
@Entity
@Table(name = "goals_profile")
class GoalsProfile implements SyncedRecord {

  @Id private UUID id;

  @Column(nullable = false)
  private UUID memberId;

  @Column(nullable = false)
  private boolean enabled;

  /** Whether the starter Life areas were created (the first time the switch went on). */
  @Column(nullable = false)
  private boolean areasSeeded;

  @Generated(event = {EventType.INSERT, EventType.UPDATE})
  @Column(insertable = false, updatable = false)
  private long version;

  @Generated(event = {EventType.INSERT, EventType.UPDATE})
  @Column(insertable = false, updatable = false)
  private Instant updatedAt;

  @Column(nullable = false)
  private boolean deleted;

  protected GoalsProfile() {}

  GoalsProfile(UUID id, UUID memberId, boolean enabled) {
    this.id = id;
    this.memberId = memberId;
    this.enabled = enabled;
  }

  void switchTo(boolean enabled) {
    this.enabled = enabled;
  }

  void markAreasSeeded() {
    this.areasSeeded = true;
  }

  @Override
  public UUID id() {
    return id;
  }

  Owner owner() {
    return new Owner(memberId);
  }

  boolean enabled() {
    return enabled;
  }

  boolean areasSeeded() {
    return areasSeeded;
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
