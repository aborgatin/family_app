package io.github.aborgatin.familyapp.ideas;

import io.github.aborgatin.familyapp.sync.SyncedRecord;
import jakarta.persistence.Column;
import jakarta.persistence.Convert;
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

  @Id private UUID id;

  @Column(nullable = false)
  private UUID authorId;

  @Column(nullable = false)
  private String title;

  @Nullable private String details;

  @Convert(converter = IdeaStatus.Column.class)
  @Column(nullable = false)
  private IdeaStatus status;

  @Column(nullable = false)
  private Instant createdAt;

  @Column(nullable = false)
  private Instant lastActivityAt;

  /** The Assistant it was suggested through, {@code null} from a device (ticket #197). */
  @Nullable private String via;

  /** Its issue link, any {@code https://} URL; {@code null} until set (ticket #197). */
  @Nullable private String issueUrl;

  @Generated(event = {EventType.INSERT, EventType.UPDATE})
  @Column(insertable = false, updatable = false)
  private long version;

  @Generated(event = {EventType.INSERT, EventType.UPDATE})
  @Column(insertable = false, updatable = false)
  private Instant updatedAt;

  @Column(nullable = false)
  private boolean deleted;

  protected Idea() {}

  /**
   * A new Idea, {@link IdeaStatus#NEW}, its last activity its creation, suggested through the
   * Assistant {@code via} ({@code null}: from a device).
   */
  Idea(
      UUID id,
      UUID authorId,
      String title,
      @Nullable String details,
      @Nullable String via,
      Instant now) {
    this.id = id;
    this.authorId = authorId;
    this.title = title;
    this.details = details;
    this.via = via;
    this.status = IdeaStatus.NEW;
    this.createdAt = now;
    this.lastActivityAt = now;
  }

  void retitle(String title) {
    this.title = title;
  }

  void describe(@Nullable String details) {
    this.details = details;
  }

  /** Sets its issue link; not an activity. */
  void link(String issueUrl) {
    this.issueUrl = issueUrl;
  }

  /**
   * Moves it to {@code status}; a move, not staying where it is, is its latest activity. Returns
   * whether it moved.
   */
  boolean move(IdeaStatus status, Instant now) {
    if (this.status == status) {
      return false;
    }
    this.status = status;
    this.lastActivityAt = now;
    return true;
  }

  /** A comment was written on it: its latest activity. */
  void commented(Instant now) {
    this.lastActivityAt = now;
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

  IdeaStatus status() {
    return status;
  }

  Instant createdAt() {
    return createdAt;
  }

  Instant lastActivityAt() {
    return lastActivityAt;
  }

  @Nullable
  String via() {
    return via;
  }

  @Nullable
  String issueUrl() {
    return issueUrl;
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
