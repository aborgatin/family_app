package io.github.aborgatin.familyapp.lists.list;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

/** Items' links to Recipes. No delete methods: they are syncable and deletes are soft (S2). */
interface ItemRecipeRepository extends Repository<ItemRecipeEntity, UUID> {

  ItemRecipeEntity saveAndFlush(ItemRecipeEntity link);

  /** Including soft-deleted ones, which an upsert restores. */
  Optional<ItemRecipeEntity> findById(UUID id);

  /** The Item's links, those to Recipes deleted since too. */
  List<ItemRecipeEntity> findByItemIdAndDeletedFalse(UUID itemId);

  /** Every link written after this Version, deleted ones included (the sync pull). */
  List<ItemRecipeEntity> findByVersionGreaterThan(long version);

  /** Soft-deletes the Item's links, as {@code ItemRepository.markDeletedInList}. */
  @Modifying(flushAutomatically = true, clearAutomatically = true)
  @Query(
      "UPDATE ItemRecipeEntity r SET r.deleted = TRUE"
          + " WHERE r.itemId = :itemId AND r.deleted = FALSE")
  void markDeletedOfItem(@Param("itemId") UUID itemId);

  /** Gives the Item's links a new Version unchanged, so the next pull sends them again. */
  @Modifying(flushAutomatically = true, clearAutomatically = true)
  @Query(
      "UPDATE ItemRecipeEntity r SET r.deleted = r.deleted"
          + " WHERE r.itemId = :itemId AND r.deleted = FALSE")
  void bumpVersionsOfItem(@Param("itemId") UUID itemId);

  /** Soft-deletes the links of the List's Items (S2). */
  @Modifying(flushAutomatically = true, clearAutomatically = true)
  @Query(
      "UPDATE ItemRecipeEntity r SET r.deleted = TRUE"
          + " WHERE r.listId = :listId AND r.deleted = FALSE")
  void markDeletedInList(@Param("listId") UUID listId);

  /** As {@code ItemRepository.bumpVersionsInList}, after a Visibility change. */
  @Modifying(flushAutomatically = true, clearAutomatically = true)
  @Query(
      "UPDATE ItemRecipeEntity r SET r.deleted = r.deleted"
          + " WHERE r.listId = :listId AND r.deleted = FALSE")
  void bumpVersionsInList(@Param("listId") UUID listId);
}
