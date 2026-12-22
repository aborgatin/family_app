package io.github.aborgatin.familyapp.links;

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
 * A Member's Pin of one Folder: it shows the Folder first on «Ссылки», for them alone. It never
 * changes: it is created, then deleted (unpinning, or with its Folder). Syncable (S1).
 */
@Entity
@Table(name = "folder_pin")
class FolderPin implements SyncedRecord {

  @Id private UUID id;

  @Column(nullable = false, updatable = false)
  private UUID folderId;

  @Column(nullable = false, updatable = false)
  private UUID memberId;

  @Generated(event = {EventType.INSERT, EventType.UPDATE})
  @Column(insertable = false, updatable = false)
  private long version;

  @Generated(event = {EventType.INSERT, EventType.UPDATE})
  @Column(insertable = false, updatable = false)
  private Instant updatedAt;

  @Column(nullable = false)
  private boolean deleted;

  protected FolderPin() {}

  FolderPin(UUID id, UUID folderId, UUID memberId) {
    this.id = id;
    this.folderId = folderId;
    this.memberId = memberId;
  }

  /** Soft delete (S2). */
  void markDeleted() {
    this.deleted = true;
  }

  @Override
  public UUID id() {
    return id;
  }

  UUID folderId() {
    return folderId;
  }

  UUID memberId() {
    return memberId;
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
