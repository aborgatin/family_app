package io.github.aborgatin.familyapp.home;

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
 * A Module choice (GLOSSARY): whether a Member's Home shows one Module, and its place there, each
 * {@code null} until the Member sets it; or the same about a Home block (#237). Syncable (S1);
 * {@code version} and {@code updatedAt} are set by the database trigger.
 */
@Entity
@Table(name = "module_choice")
class ModuleChoice implements SyncedRecord {

  @Id private UUID id;

  @Column(nullable = false)
  private UUID memberId;

  /**
   * The Module's id in the web app ({@code ideas}), or a Home block's code ({@code block:today}).
   */
  @Column(nullable = false)
  private String module;

  @Nullable private Boolean shown;

  @Nullable private Double position;

  @Generated(event = {EventType.INSERT, EventType.UPDATE})
  @Column(insertable = false, updatable = false)
  private long version;

  @Generated(event = {EventType.INSERT, EventType.UPDATE})
  @Column(insertable = false, updatable = false)
  private Instant updatedAt;

  @Column(nullable = false)
  private boolean deleted;

  protected ModuleChoice() {}

  ModuleChoice(UUID id, UUID memberId, String module) {
    this.id = id;
    this.memberId = memberId;
    this.module = module;
  }

  void show(@Nullable Boolean shown) {
    this.shown = shown;
  }

  void moveTo(@Nullable Double position) {
    this.position = position;
  }

  @Override
  public UUID id() {
    return id;
  }

  UUID memberId() {
    return memberId;
  }

  String module() {
    return module;
  }

  @Nullable
  Boolean shown() {
    return shown;
  }

  @Nullable
  Double position() {
    return position;
  }

  @Override
  public long version() {
    return version;
  }

  Instant updatedAt() {
    return updatedAt;
  }

  @Override
  public boolean deleted() {
    return deleted;
  }
}
