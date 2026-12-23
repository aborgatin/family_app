package io.github.aborgatin.familyapp.recipes;

import io.github.aborgatin.familyapp.lists.ItemNames;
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
 * Whether one Ingredient name is usually at home (GLOSSARY "Usually at home"), for the whole Family
 * and every Shopping list; a name without a row is bought. Syncable (S1); {@code version} and
 * {@code updatedAt} are set by the database trigger.
 */
@Entity
@Table(name = "usually_at_home")
class UsuallyAtHome implements SyncedRecord {

  /** The namespace of the ids, the web's too ({@code useUsuallyAtHome.ts}); never changes. */
  private static final UUID NAMESPACE = UUID.fromString("5b1f0a52-6c0e-4d0b-9a63-0e6f8f3d2c17");

  @Id private UUID id;

  /** The name's key ({@link ItemNames#key}), one row each. */
  @Column(nullable = false, updatable = false)
  private String name;

  @Column(nullable = false)
  private boolean atHome;

  @Generated(event = {EventType.INSERT, EventType.UPDATE})
  @Column(insertable = false, updatable = false)
  private long version;

  @Generated(event = {EventType.INSERT, EventType.UPDATE})
  @Column(insertable = false, updatable = false)
  private Instant updatedAt;

  @Column(nullable = false)
  private boolean deleted;

  protected UsuallyAtHome() {}

  UsuallyAtHome(String name, boolean atHome) {
    this.id = idOf(name);
    this.name = ItemNames.key(name);
    this.atHome = atHome;
  }

  /** The id of the name's row, the same on every device and here (sync.md "Client UUIDs"). */
  static UUID idOf(String name) {
    return NameBasedId.of(NAMESPACE, ItemNames.key(name));
  }

  void set(boolean atHome) {
    this.atHome = atHome;
  }

  @Override
  public UUID id() {
    return id;
  }

  String name() {
    return name;
  }

  boolean atHome() {
    return atHome;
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
