package io.github.aborgatin.familyapp.links;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

/** Kept pages. No delete methods: they are syncable and deletes are soft (S2). */
interface KeptPageRepository extends Repository<KeptPage, UUID> {

  KeptPage saveAndFlush(KeptPage page);

  /** Including soft-deleted ones. */
  Optional<KeptPage> findById(UUID id);

  Optional<KeptPage> findByLinkIdAndDeletedFalse(UUID linkId);

  List<KeptPage> findByLinkIdInAndDeletedFalse(Collection<UUID> linkIds);

  /** The Kept page that names the picture, unless it was deleted. */
  @Query(
      nativeQuery = true,
      value =
          "SELECT * FROM kept_page WHERE NOT deleted"
              + " AND picture_ids @> ARRAY[CAST(:pictureId AS uuid)]")
  Optional<KeptPage> findByPicture(@Param("pictureId") UUID pictureId);

  /** The pictures of the Kept pages of the Folder's Links. */
  @Query(
      nativeQuery = true,
      value =
          "SELECT unnest(p.picture_ids) FROM kept_page p JOIN link l ON l.id = p.link_id"
              + " WHERE l.folder_id = :folderId AND NOT p.deleted")
  List<UUID> pictureIdsInFolder(@Param("folderId") UUID folderId);

  /** Every Kept page written after this Version, deleted ones included (for the pull). */
  List<KeptPage> findByVersionGreaterThan(long version);

  /**
   * Soft-deletes the Kept pages of the Folder's Links (S2): each gets a new Version from the
   * trigger. Clears the persistence context, as {@link LinkRepository#markDeletedInFolder}.
   */
  @Modifying(flushAutomatically = true, clearAutomatically = true)
  @Query(
      "UPDATE KeptPage p SET p.deleted = TRUE WHERE p.deleted = FALSE"
          + " AND p.linkId IN (SELECT l.id FROM Link l WHERE l.folderId = :folderId)")
  void markDeletedInFolder(@Param("folderId") UUID folderId);

  /**
   * Gives the Kept pages of the Folder's Links a new Version without changing them, so the next
   * pull sends them again after a Visibility change: with their fields, or as tombstones.
   */
  @Modifying(flushAutomatically = true, clearAutomatically = true)
  @Query(
      "UPDATE KeptPage p SET p.author = p.author WHERE p.deleted = FALSE"
          + " AND p.linkId IN (SELECT l.id FROM Link l WHERE l.folderId = :folderId)")
  void bumpVersionsInFolder(@Param("folderId") UUID folderId);

  /** {@link #bumpVersionsInFolder}, for the one of this Link, which has moved. */
  @Modifying(flushAutomatically = true, clearAutomatically = true)
  @Query("UPDATE KeptPage p SET p.author = p.author WHERE p.deleted = FALSE AND p.linkId = :linkId")
  void bumpVersionOf(@Param("linkId") UUID linkId);
}
