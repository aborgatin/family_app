package io.github.aborgatin.familyapp.links;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.repository.Repository;

/** The Folder each Member used last. */
interface LastFolderRepository extends Repository<LastFolder, UUID> {

  LastFolder saveAndFlush(LastFolder lastFolder);

  Optional<LastFolder> findByMemberId(UUID memberId);

  /** The Member's row, when it was written after this Version (for the pull). */
  List<LastFolder> findByMemberIdAndVersionGreaterThan(UUID memberId, long version);
}
