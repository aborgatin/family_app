package io.github.aborgatin.familyapp.ideas;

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
 * An Idea (GLOSSARY): a Member's suggestion for the app, a title and optional details, with an Idea
 * status. Syncable (S1); {@code version} and {@code updatedAt} are set by the database trigger.
 */
@Entity
@Table(name = "idea")
class Idea implements SyncedRecord {

  /** The status every Idea starts in, the only one in which its author may change or delete it. */
  static final String NEW = "new";

  @Id private UUID id;

  @Column(nullable = false)
  private UUID authorId;

  @Column(nullable = false)
  private String title;

  @Nullable private String details;

  @Column(nullable = false)
  private String status;

  @Column(nullable = false)
  private Instant createdAt;

  @Column(nullable = false)
  private Instant lastActivityAt;

  @Generated(event = {EventType.INSERT, EventType.UPDATE})
  @Column(insertable = false, updatable = false)
  private long version;

  @Generated(event = {EventType.INSERT, EventType.UPDATE})
  @Column(insertable = false, updatable = false)
  private Instant updatedAt;

  @Column(nullable = false)
  private boolean deleted;

  protected Idea() {}

  /** A new Idea, {@link #NEW}, its last activity its creation. */
  Idea(UUID id, UUID authorId, String title, @Nullable String details, Instant now) {
    this.id = id;
    this.authorId = authorId;
    this.title = title;
    this.details = details;
    this.status = NEW;
    this.createdAt = now;
    this.lastActivityAt = now;
  }

  void retitle(String title) {
    this.title = title;
  }

  void describe(@Nullable String details) {
    this.details = details;
  }

  void markDeleted() {
    this.deleted = true;
  }

  @Override
  public UUID id() {
    return id;
  }

  UUID authorId() {
    return authorId;
  }

  String title() {
    return title;
  }

  @Nullable
  String details() {
    return details;
  }

  String status() {
    return status;
  }

  Instant createdAt() {
    return createdAt;
  }

  Instant lastActivityAt() {
    return lastActivityAt;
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
