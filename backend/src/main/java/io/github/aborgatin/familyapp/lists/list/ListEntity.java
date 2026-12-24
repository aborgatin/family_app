package io.github.aborgatin.familyapp.lists.list;

import io.github.aborgatin.familyapp.error.ApiException;
import io.github.aborgatin.familyapp.icon.IconSet;
import io.github.aborgatin.familyapp.lists.ListKind;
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
 * A List (GLOSSARY): a Shopping list, Todo list or Wish list, Private or Shared. Named {@code
 * ListEntity} only so that it doesn't shadow {@code java.util.List}. Syncable (S1): the client
 * generates the id (S3), and {@code version} and {@code updatedAt} are set by the database trigger
 * on every INSERT and UPDATE (S2). The Owner and created at are set once, by the server.
 */
@Entity
@Table(name = "list")
class ListEntity implements SyncedRecord {

  @Id private UUID id;

  @Column(nullable = false)
  private String name;

  @Enumerated(EnumType.STRING)
  @Column(nullable = false)
  private ListKind kind;

  @Enumerated(EnumType.STRING)
  @Column(nullable = false)
  private Visibility visibility;

  /**
   * The Unnamed category's place among the List's Categories (ordered like their positions). Only a
   * Shopping list shows Categories; 0 for a new List.
   */
  @Column(nullable = false)
  private double unnamedCategoryPosition;

  @Column(nullable = false, updatable = false)
  private UUID ownerId;

  /** The Child a Child list is about, for good; none for every other List. */
  @Column(updatable = false)
  @Nullable
  private UUID childId;

  /**
   * The Goal a Goal list holds the steps of (spec #151), for good; none for every other List. A
   * Goal list is a Private Todo list of the Goal's Member, which nobody else pulls at all.
   */
  @Column(updatable = false)
  @Nullable
  private UUID goalId;

  @Column(nullable = false, updatable = false)
  private Instant createdAt;

  /**
   * Hide done (ticket #93): a Todo list's Done items marked Done up to this moment are hidden from
   * «Выполнено». Set only by the server's clock, when a Member presses «Скрыть»; none until then.
   */
  @Nullable private Instant doneHiddenAt;

  /**
   * The id of the press of «Скрыть» that set {@code doneHiddenAt}: a repeat of it changes nothing.
   */
  @Nullable private UUID doneHiddenPress;

  /**
   * Keep bought in place (spec #145): a Shopping list's Done items stay in their Category instead
   * of moving to «Куплено», for every Member. Only a Shopping list has it on; off for a new List.
   */
  @Column(nullable = false)
  private boolean keepBoughtInPlace;

  /**
   * The List icon's picture (ticket #212), a code from the {@link IconSet}; none means the List
   * kind's picture.
   */
  @Nullable private String icon;

  /** The List icon's colour, a code from the {@link IconSet}; none means the kind's colour. */
  @Nullable private String iconColor;

  @Generated(event = {EventType.INSERT, EventType.UPDATE})
  @Column(insertable = false, updatable = false)
  private long version;

  @Generated(event = {EventType.INSERT, EventType.UPDATE})
  @Column(insertable = false, updatable = false)
  private Instant updatedAt;

  @Column(nullable = false)
  private boolean deleted;

  protected ListEntity() {}

  ListEntity(
      UUID id,
      UUID ownerId,
      @Nullable UUID childId,
      @Nullable UUID goalId,
      Instant createdAt,
      ListDetails details) {
    this.id = id;
    this.ownerId = ownerId;
    this.childId = childId;
    this.goalId = goalId;
    this.createdAt = createdAt;
    this.kind = details.kind();
    replace(details);
  }

  /** Sets the fields that may change after creation; the kind never does. */
  void replace(ListDetails details) {
    this.name = details.name();
    this.visibility = details.visibility();
    this.unnamedCategoryPosition = details.unnamedCategoryPosition();
  }

  /**
   * Hides the Done items marked Done up to {@code now} (the server's clock), for this {@code press}
   * of «Скрыть»; the press that set the moment, sent again, leaves it as it is (S3).
   */
  void hideDone(UUID press, Instant now) {
    if (press.equals(doneHiddenPress)) {
      return;
    }
    this.doneHiddenPress = press;
    this.doneHiddenAt = now;
  }

  /** Turns Keep bought in place on or off; the caller checks that only a Shopping list has it. */
  void keepBoughtInPlace(boolean keep) {
    this.keepBoughtInPlace = keep;
  }

  /** Sets the List icon's picture; {@code null} goes back to the kind's. */
  void icon(@Nullable String icon) {
    this.icon = icon;
  }

  /** Sets the List icon's colour; {@code null} goes back to the kind's. */
  void iconColor(@Nullable String iconColor) {
    this.iconColor = iconColor;
  }

  /** Soft delete (S2): the row stays and its Version advances. */
  void markDeleted() {
    this.deleted = true;
  }

  /**
   * {@code list.not_found} for {@code listId}: the List is unknown, or another Member's Private one
   * (A1), which is treated as unknown.
   */
  static ApiException notFound(UUID listId) {
    return new ApiException(
        HttpStatus.NOT_FOUND, "list.not_found", Map.of("listId", listId.toString()));
  }

  /** Whether this Member may see the List: every Shared List, and their own Private ones (A1). */
  boolean visibleTo(UUID memberId) {
    return visibility == Visibility.SHARED || ownerId.equals(memberId);
  }

  /**
   * Whether a pull leaves the List out for this Member entirely, without even a tombstone: another
   * Member's Goal list (spec #151), unlike other Private Lists, whose tombstones a pull sends.
   */
  boolean leftOutFor(UUID memberId) {
    return goalId != null && !visibleTo(memberId);
  }

  @Override
  public UUID id() {
    return id;
  }

  String name() {
    return name;
  }

  ListKind kind() {
    return kind;
  }

  Visibility visibility() {
    return visibility;
  }

  double unnamedCategoryPosition() {
    return unnamedCategoryPosition;
  }

  UUID ownerId() {
    return ownerId;
  }

  @Nullable
  UUID childId() {
    return childId;
  }

  @Nullable
  UUID goalId() {
    return goalId;
  }

  Instant createdAt() {
    return createdAt;
  }

  @Nullable
  Instant doneHiddenAt() {
    return doneHiddenAt;
  }

  boolean keepBoughtInPlace() {
    return keepBoughtInPlace;
  }

  @Nullable
  String icon() {
    return icon;
  }

  @Nullable
  String iconColor() {
    return iconColor;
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
