package io.github.aborgatin.familyapp.links;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

/** Links. No delete methods: they are syncable and deletes are soft (S2). */
interface LinkRepository extends Repository<Link, UUID> {

  Link saveAndFlush(Link link);

  /** Including soft-deleted ones. */
  Optional<Link> findById(UUID id);

  List<Link> findByIdInAndDeletedFalse(Collection<UUID> ids);

  List<Link> findByFolderIdInAndDeletedFalse(Collection<UUID> folderIds);

  /** The Link whose picture this is, unless it was deleted. */
  Optional<Link> findByPictureIdAndDeletedFalse(UUID pictureId);

  boolean existsByPictureIdAndDeletedFalse(UUID pictureId);

  /** The pictures of the Folder's Links. */
  @Query(
      "SELECT l.pictureId FROM Link l WHERE l.folderId = :folderId AND l.deleted = FALSE"
          + " AND l.pictureId IS NOT NULL")
  List<UUID> pictureIdsInFolder(@Param("folderId") UUID folderId);

  /** The Link whose Kept video this is, unless it was deleted. */
  @Query("SELECT l FROM Link l WHERE l.video.id = :videoId AND l.deleted = FALSE")
  Optional<Link> findByVideoId(@Param("videoId") UUID videoId);

  /** The Kept videos of the Folder's Links. */
  @Query(
      "SELECT l.video.id FROM Link l WHERE l.folderId = :folderId AND l.deleted = FALSE"
          + " AND l.video.id IS NOT NULL")
  List<UUID> videoIdsInFolder(@Param("folderId") UUID folderId);

  /** Every Link written after this Version, deleted ones included (for the pull). */
  List<Link> findByVersionGreaterThan(long version);

  /**
   * Soft-deletes the Folder's Links (S2): each gets a new Version from the trigger. Clears the
   * persistence context, so later operations of the same push see them deleted.
   */
  @Modifying(flushAutomatically = true, clearAutomatically = true)
  @Query("UPDATE Link l SET l.deleted = TRUE WHERE l.folderId = :folderId AND l.deleted = FALSE")
  void markDeletedInFolder(@Param("folderId") UUID folderId);

  /**
   * Gives the Folder's Links a new Version without changing them, so the next pull sends them again
   * after a Visibility change: with their fields, or as tombstones.
   */
  @Modifying(flushAutomatically = true, clearAutomatically = true)
  @Query(
      "UPDATE Link l SET l.address = l.address WHERE l.folderId = :folderId AND l.deleted = FALSE")
  void bumpVersionsInFolder(@Param("folderId") UUID folderId);
}
