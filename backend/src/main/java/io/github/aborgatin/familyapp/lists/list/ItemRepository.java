package io.github.aborgatin.familyapp.lists.list;

import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

/** Items. Deliberately has no delete methods: Items are syncable and deletes are soft (S2). */
interface ItemRepository extends Repository<ItemEntity, UUID> {

  ItemEntity saveAndFlush(ItemEntity item);

  /** The Item with this id, deleted or not, so an operation can tell "deleted" from "new". */
  Optional<ItemEntity> findById(UUID id);

  /** The Items with these ids, deleted or not. */
  List<ItemEntity> findAllById(Iterable<UUID> ids);

  /**
   * The open Items, not deleted, with a Due date from {@code from} to {@code to}, both included.
   * Only todo items have one.
   */
  @Query(
      "SELECT i FROM ItemEntity i WHERE i.deleted = FALSE AND i.done = FALSE"
          + " AND i.dueDate BETWEEN :from AND :to")
  List<ItemEntity> findOpenDueBetween(@Param("from") LocalDate from, @Param("to") LocalDate to);

  /**
   * How many Items each of these Lists has, open and Done, not deleted: rows of {@code [listId,
   * done, count]}, a List without Items left out.
   */
  @Query(
      "SELECT i.listId, i.done, COUNT(i) FROM ItemEntity i WHERE i.deleted = FALSE"
          + " AND i.listId IN :listIds GROUP BY i.listId, i.done")
  List<Object[]> countByListAndDone(@Param("listIds") Collection<UUID> listIds);

  /** The Items of these Lists not deleted. */
  List<ItemEntity> findByListIdInAndDeletedFalse(Collection<UUID> listIds);

  /** The List's Items not deleted. */
  List<ItemEntity> findByListIdAndDeletedFalse(UUID listId);

  /** The open Items, not deleted, with a Due date up to {@code to}, included. */
  @Query(
      "SELECT i FROM ItemEntity i WHERE i.deleted = FALSE AND i.done = FALSE"
          + " AND i.dueDate <= :to")
  List<ItemEntity> findOpenDueUntil(@Param("to") LocalDate to);

  /** Every Item written after this Version, deleted ones included (the sync pull). */
  List<ItemEntity> findByVersionGreaterThan(long version);

  /**
   * Soft-deletes the List's Items (S2): each gets a new Version from the trigger. Clears the
   * persistence context, so later operations of the same push see them deleted.
   */
  @Modifying(flushAutomatically = true, clearAutomatically = true)
  @Query("UPDATE ItemEntity i SET i.deleted = TRUE WHERE i.listId = :listId AND i.deleted = FALSE")
  void markDeletedInList(@Param("listId") UUID listId);

  /**
   * Gives the List's Items a new Version without changing them (the trigger runs on any UPDATE), so
   * the next pull sends them again: after a Visibility change they arrive with their fields on a
   * phone that may now see the List, or as tombstones on one that no longer may.
   */
  @Modifying(flushAutomatically = true, clearAutomatically = true)
  @Query("UPDATE ItemEntity i SET i.text = i.text WHERE i.listId = :listId AND i.deleted = FALSE")
  void bumpVersionsInList(@Param("listId") UUID listId);

  /** {@link #bumpVersionsInList} for one Item. */
  @Modifying(flushAutomatically = true, clearAutomatically = true)
  @Query("UPDATE ItemEntity i SET i.text = i.text WHERE i.id = :id")
  void bumpVersion(@Param("id") UUID id);

  /**
   * Removes the Assignee from every Item of the List, Done ones included, when the List is made
   * Private (spec #81): nobody else sees it any more.
   */
  @Modifying(flushAutomatically = true, clearAutomatically = true)
  @Query(
      "UPDATE ItemEntity i SET i.assigneeId = NULL WHERE i.listId = :listId"
          + " AND i.assigneeId IS NOT NULL")
  void clearAssigneesInList(@Param("listId") UUID listId);

  /**
   * Moves the Category's Items, Done ones included, to the Unnamed category when the Category is
   * deleted: each gets a new Version from the trigger, so devices pull them there.
   */
  @Modifying(flushAutomatically = true, clearAutomatically = true)
  @Query(
      "UPDATE ItemEntity i SET i.categoryId = NULL WHERE i.categoryId = :categoryId"
          + " AND i.deleted = FALSE")
  void moveToUnnamedCategory(@Param("categoryId") UUID categoryId);
}
