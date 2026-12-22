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
 * The Folder a Member last saved a Link into themselves, offered first for the next one. One row
 * per Member, written by the server when it creates the Link. It may name a Folder that is gone or
 * that the Member no longer sees: readers fall back. Syncable (S1), pull-only.
 */
@Entity
@Table(name = "last_folder")
class LastFolder implements SyncedRecord {

  @Id private UUID id;

  @Column(nullable = false, updatable = false)
  private UUID memberId;

  @Column(nullable = false)
  private UUID folderId;

  @Generated(event = {EventType.INSERT, EventType.UPDATE})
  @Column(insertable = false, updatable = false)
  private long version;

  @Generated(event = {EventType.INSERT, EventType.UPDATE})
  @Column(insertable = false, updatable = false)
  private Instant updatedAt;

  @Column(nullable = false)
  private boolean deleted;

  protected LastFolder() {}

  LastFolder(UUID memberId, UUID folderId) {
    this.id = UUID.randomUUID();
    this.memberId = memberId;
    this.folderId = folderId;
  }

  void folder(UUID folderId) {
    this.folderId = folderId;
  }

  @Override
  public UUID id() {
    return id;
  }

  UUID folderId() {
    return folderId;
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
