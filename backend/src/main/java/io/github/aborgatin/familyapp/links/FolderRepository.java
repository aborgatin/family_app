package io.github.aborgatin.familyapp.links;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.repository.Repository;

/** Folders. No delete methods: they are syncable and deletes are soft (S2). */
interface FolderRepository extends Repository<Folder, UUID> {

  Folder saveAndFlush(Folder folder);

  /** Including soft-deleted ones, so an operation can tell "deleted" from "new". */
  Optional<Folder> findById(UUID id);

  /** Those with these ids, deleted or not. */
  List<Folder> findAllById(Iterable<UUID> ids);

  List<Folder> findByDeletedFalse();

  /** Every Folder written after this Version, deleted ones included (for the pull). */
  List<Folder> findByVersionGreaterThan(long version);
}
