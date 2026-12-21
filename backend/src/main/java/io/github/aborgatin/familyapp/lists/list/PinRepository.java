package io.github.aborgatin.familyapp.lists.list;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

/** Pins. No delete methods: they are syncable and deletes are soft (S2). */
interface PinRepository extends Repository<PinEntity, UUID> {

  PinEntity saveAndFlush(PinEntity pin);

  /** Including soft-deleted ones, so an upsert can tell "deleted" from "new". */
  Optional<PinEntity> findById(UUID id);

  /** Every Pin written after this Version, deleted ones included (for the pull). */
  List<PinEntity> findByVersionGreaterThan(long version);

  /**
   * Soft-deletes the List's Pins, everyone's (S2): each gets a new Version from the trigger. Clears
   * the persistence context, so later operations of the same push see them deleted.
   */
  @Modifying(flushAutomatically = true, clearAutomatically = true)
  @Query("UPDATE PinEntity p SET p.deleted = TRUE WHERE p.listId = :listId AND p.deleted = FALSE")
  void markDeletedOfList(@Param("listId") UUID listId);
}
