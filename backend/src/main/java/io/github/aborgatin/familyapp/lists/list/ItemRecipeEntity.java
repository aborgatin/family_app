package io.github.aborgatin.familyapp.lists.list;

import io.github.aborgatin.familyapp.sync.NameBasedId;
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
 * That an Item of a Shopping list was added for a Recipe (#256). The Recipe is only an id here:
 * this module knows nothing of Recipes. Syncable (S1); {@code version} and {@code updatedAt} are
 * set by the database trigger.
 */
@Entity
@Table(name = "item_recipe")
class ItemRecipeEntity implements SyncedRecord {

  @Id private UUID id;

  @Column(nullable = false, updatable = false)
  private UUID itemId;

  @Column(nullable = false, updatable = false)
  private UUID recipeId;

  /** The Item's List, whose Visibility the link follows. */
  @Column(nullable = false, updatable = false)
  private UUID listId;

  @Generated(event = {EventType.INSERT, EventType.UPDATE})
  @Column(insertable = false, updatable = false)
  private long version;

  @Generated(event = {EventType.INSERT, EventType.UPDATE})
  @Column(insertable = false, updatable = false)
  private Instant updatedAt;

  @Column(nullable = false)
  private boolean deleted;

  protected ItemRecipeEntity() {}

  ItemRecipeEntity(ItemEntity item, UUID recipeId) {
    this.id = idOf(item.id(), recipeId);
    this.itemId = item.id();
    this.recipeId = recipeId;
    this.listId = item.listId();
  }

  /** The id of the link, the same on every device and here (sync.md "Client UUIDs"). */
  static UUID idOf(UUID itemId, UUID recipeId) {
    return NameBasedId.of(itemId, recipeId.toString());
  }

  /** Soft delete (S2). */
  void markDeleted() {
    this.deleted = true;
  }

  void restore() {
    this.deleted = false;
  }

  @Override
  public UUID id() {
    return id;
  }

  UUID itemId() {
    return itemId;
  }

  UUID recipeId() {
    return recipeId;
  }

  UUID listId() {
    return listId;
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
