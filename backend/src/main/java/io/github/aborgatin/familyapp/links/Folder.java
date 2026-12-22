package io.github.aborgatin.familyapp.links;

import io.github.aborgatin.familyapp.error.ApiException;
import io.github.aborgatin.familyapp.lists.Visibility;
import io.github.aborgatin.familyapp.sync.SyncedRecord;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import org.hibernate.annotations.Generated;
import org.hibernate.generator.EventType;
import org.springframework.http.HttpStatus;
import org.springframework.lang.Nullable;

/**
 * A Folder (GLOSSARY): a named collection of Links, Private or Shared. Syncable (S1): the client
 * generates the id (S3), the server a starting Folder's; {@code version} and {@code updatedAt} are
 * set by the database trigger (S2). The Owner, created at and {@code starting} are set once, by the
 * server.
 */
@Entity
@Table(name = "folder")
class Folder implements SyncedRecord {

  @Id private UUID id;

  @Column(nullable = false)
  private String name;

  @Enumerated(EnumType.STRING)
  @Column(nullable = false)
  private Visibility visibility;

  @Column(nullable = false, updatable = false)
  private UUID ownerId;

  /** The Folder «Моё» made for its Owner ({@link StartingFolders}), whatever it is called now. */
  @Column(nullable = false, updatable = false)
  private boolean starting;

  /** The icon's picture, a code from {@code icon.IconSet}; none: the default one. */
  @Nullable private String icon;

  /** The icon's colour, the same way. */
  @Nullable private String iconColor;

  @Column(nullable = false, updatable = false)
  private Instant createdAt;

  @Generated(event = {EventType.INSERT, EventType.UPDATE})
  @Column(insertable = false, updatable = false)
  private long version;

  @Generated(event = {EventType.INSERT, EventType.UPDATE})
  @Column(insertable = false, updatable = false)
  private Instant updatedAt;

  @Column(nullable = false)
  private boolean deleted;

  protected Folder() {}

  private Folder(
      UUID id,
      UUID ownerId,
      String name,
      Visibility visibility,
      boolean starting,
      Instant createdAt) {
    this.id = id;
    this.ownerId = ownerId;
    this.name = name;
    this.visibility = visibility;
    this.starting = starting;
    this.createdAt = createdAt;
  }

  /** A Folder a Member creates, who becomes its Owner. */
  static Folder of(UUID id, UUID ownerId, String name, Visibility visibility, Instant now) {
    return new Folder(id, ownerId, name, visibility, false, now);
  }

  /** The Private Folder a Member starts with. */
  static Folder startingFor(UUID ownerId, String name, Instant now) {
    return new Folder(UUID.randomUUID(), ownerId, name, Visibility.PRIVATE, true, now);
  }

  void rename(String name) {
    this.name = name;
  }

  void visibility(Visibility visibility) {
    this.visibility = visibility;
  }

  void icon(@Nullable String icon) {
    this.icon = icon;
  }

  void iconColor(@Nullable String iconColor) {
    this.iconColor = iconColor;
  }

  /** Soft delete (S2). */
  void markDeleted() {
    this.deleted = true;
  }

  /**
   * {@code folder.not_found}: the Folder is unknown, or another Member's Private one (A1), which is
   * treated as unknown.
   */
  static ApiException notFound(UUID folderId) {
    return new ApiException(
        HttpStatus.NOT_FOUND, "folder.not_found", Map.of("folderId", folderId.toString()));
  }

  /** Whether this Member may see the Folder: every Shared one, and their own Private ones (A1). */
  boolean visibleTo(UUID memberId) {
    return visibility == Visibility.SHARED || ownerId.equals(memberId);
  }

  @Override
  public UUID id() {
    return id;
  }

  String name() {
    return name;
  }

  Visibility visibility() {
    return visibility;
  }

  boolean isPrivate() {
    return visibility == Visibility.PRIVATE;
  }

  UUID ownerId() {
    return ownerId;
  }

  boolean starting() {
    return starting;
  }

  @Nullable
  String icon() {
    return icon;
  }

  @Nullable
  String iconColor() {
    return iconColor;
  }

  Instant createdAt() {
    return createdAt;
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
