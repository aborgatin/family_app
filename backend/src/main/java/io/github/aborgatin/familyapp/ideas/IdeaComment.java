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
 * A comment of an Idea's Discussion (GLOSSARY): its text, whether it is a Question to the author
 * and whether it gives the reason the Idea is declined. Never changed once written. Syncable (S1);
 * {@code version} and {@code updatedAt} are set by the database trigger.
 */
@Entity
@Table(name = "idea_comment")
class IdeaComment implements SyncedRecord {

  @Id private UUID id;

  @Column(nullable = false)
  private UUID ideaId;

  @Column(nullable = false)
  private UUID authorId;

  @Column(nullable = false)
  private String text;

  @Column(nullable = false)
  private boolean asksAuthor;

  @Column(nullable = false)
  private boolean declines;

  @Column(nullable = false)
  private Instant createdAt;

  /** The Assistant it was written through, {@code null} from a device (ticket #197). */
  @Nullable private String via;

  @Generated(event = {EventType.INSERT, EventType.UPDATE})
  @Column(insertable = false, updatable = false)
  private long version;

  @Generated(event = {EventType.INSERT, EventType.UPDATE})
  @Column(insertable = false, updatable = false)
  private Instant updatedAt;

  @Column(nullable = false)
  private boolean deleted;

  protected IdeaComment() {}

  IdeaComment(
      UUID id,
      UUID ideaId,
      UUID authorId,
      String text,
      boolean asksAuthor,
      boolean declines,
      @Nullable String via,
      Instant now) {
    this.id = id;
    this.ideaId = ideaId;
    this.authorId = authorId;
    this.text = text;
    this.asksAuthor = asksAuthor;
    this.declines = declines;
    this.via = via;
    this.createdAt = now;
  }

  void markDeleted() {
    this.deleted = true;
  }

  @Override
  public UUID id() {
    return id;
  }

  UUID ideaId() {
    return ideaId;
  }

  UUID authorId() {
    return authorId;
  }

  String text() {
    return text;
  }

  boolean asksAuthor() {
    return asksAuthor;
  }

  boolean declines() {
    return declines;
  }

  Instant createdAt() {
    return createdAt;
  }

  @Nullable
  String via() {
    return via;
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
