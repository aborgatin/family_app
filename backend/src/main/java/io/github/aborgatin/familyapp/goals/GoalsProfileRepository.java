package io.github.aborgatin.familyapp.goals;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.repository.Repository;

/** Goals profiles. No delete methods: they are syncable and deletes are soft (S2). */
interface GoalsProfileRepository extends Repository<GoalsProfile, UUID> {

  GoalsProfile saveAndFlush(GoalsProfile profile);

  /** Including soft-deleted ones. */
  Optional<GoalsProfile> findById(UUID id);

  /** The Member's live profile, if they ever turned the switch on. */
  Optional<GoalsProfile> findByMemberIdAndDeletedFalse(UUID memberId);

  /** The live profiles with the Goals switch on. */
  List<GoalsProfile> findByEnabledTrueAndDeletedFalse();

  /** Every profile written after this Version, deleted ones included (for the pull). */
  List<GoalsProfile> findByVersionGreaterThan(long version);
}
