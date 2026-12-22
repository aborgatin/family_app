package io.github.aborgatin.familyapp.links;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

/** Pins of Folders. No delete methods: they are syncable and deletes are soft (S2). */
interface FolderPinRepository extends Repository<FolderPin, UUID> {

  FolderPin saveAndFlush(FolderPin pin);

  /** Including soft-deleted ones. */
  Optional<FolderPin> findById(UUID id);

  List<FolderPin> findByMemberIdAndDeletedFalse(UUID memberId);

  /** The Member's Pins written after this Version, deleted ones included (for the pull). */
  List<FolderPin> findByMemberIdAndVersionGreaterThan(UUID memberId, long version);

  /** Soft-deletes the Folder's Pins, everyone's (S2). */
  @Modifying(flushAutomatically = true, clearAutomatically = true)
  @Query(
      "UPDATE FolderPin p SET p.deleted = TRUE WHERE p.folderId = :folderId AND p.deleted = FALSE")
  void markDeletedOfFolder(@Param("folderId") UUID folderId);
}
