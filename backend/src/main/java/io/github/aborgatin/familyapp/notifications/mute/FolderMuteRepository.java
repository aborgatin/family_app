package io.github.aborgatin.familyapp.notifications.mute;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

/** Mutes of Folders. No delete methods: they are syncable and deletes are soft (S2). */
interface FolderMuteRepository extends Repository<FolderMute, UUID> {

  FolderMute saveAndFlush(FolderMute mute);

  /** Including soft-deleted ones, so an upsert can tell "deleted" from "new". */
  Optional<FolderMute> findById(UUID id);

  /** The Member's Mutes written after this Version, deleted ones included (for the pull). */
  List<FolderMute> findByMemberIdAndVersionGreaterThan(UUID memberId, long version);

  /** The Folder's live Mutes, for sending a Batch. */
  List<FolderMute> findByFolderIdAndDeletedFalse(UUID folderId);

  /**
   * Soft-deletes the Folder's Mutes (S2): each gets a new Version from the trigger. Clears the
   * persistence context, so later operations of the same push see them deleted.
   */
  @Modifying(flushAutomatically = true, clearAutomatically = true)
  @Query("UPDATE FolderMute m SET m.deleted = TRUE WHERE m.folderId = :folderId AND NOT m.deleted")
  void markDeletedOfFolder(@Param("folderId") UUID folderId);
}
