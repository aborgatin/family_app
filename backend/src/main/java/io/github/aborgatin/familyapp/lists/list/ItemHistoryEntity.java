package io.github.aborgatin.familyapp.lists.list;

import io.github.aborgatin.familyapp.lists.ItemNames;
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
 * One name of a Shopping list's Item history (GLOSSARY): one row per List and normalised name
 * ({@link ItemNames#key}), with the latest spelling, when it was last used and its last Category.
 * Syncable for the pull (S1); the server makes the id and writes the row, and {@code version} and
 * {@code updatedAt} are set by the database trigger (S2).
 */
@Entity
@Table(name = "item_history")
class ItemHistoryEntity implements SyncedRecord {

  @Id private UUID id;

  @Column(nullable = false, updatable = false)
  private UUID listId;

  @Column(nullable = false, updatable = false)
  private String normalizedName;

  @Column(nullable = false)
  private String name;

  @Column(nullable = false)
  private Instant lastUsedAt;

  /** The Category the name last had in the List; {@code null}: the Unnamed category. */
  @Nullable private UUID categoryId;

  @Generated(event = {EventType.INSERT, EventType.UPDATE})
  @Column(insertable = false, updatable = false)
  private long version;

  @Generated(event = {EventType.INSERT, EventType.UPDATE})
  @Column(insertable = false, updatable = false)
  private Instant updatedAt;

  @Column(nullable = false)
  private boolean deleted;

  protected ItemHistoryEntity() {}

  ItemHistoryEntity(UUID listId, String name, @Nullable UUID categoryId, Instant at) {
    this.id = UUID.randomUUID();
    this.listId = listId;
    this.normalizedName = ItemNames.key(name);
    used(name, categoryId, at);
  }

  /**
   * The name was used again: its latest spelling is shown from now on, and a removed name comes
   * back (a later use beats an earlier delete, ticket #78).
   */
  void used(String name, @Nullable UUID categoryId, Instant at) {
    this.name = name.strip();
    this.categoryId = categoryId;
    this.lastUsedAt = at;
    this.deleted = false;
  }

  /** An Item with the name was moved to this Category, which is no use of the name. */
  void moveTo(@Nullable UUID categoryId) {
    this.categoryId = categoryId;
  }

  /** A Member removed the name (a typo); the next use revives it ({@link #used}). */
  void markDeleted() {
    this.deleted = true;
  }

  @Override
  public UUID id() {
    return id;
  }

  UUID listId() {
    return listId;
  }

  String name() {
    return name;
  }

  @Nullable
  UUID categoryId() {
    return categoryId;
  }

  Instant lastUsedAt() {
    return lastUsedAt;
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
