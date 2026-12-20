package io.github.aborgatin.familyapp.goals;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.repository.Repository;

/** Life areas. No delete methods: they are syncable and deletes are soft (S2). */
interface LifeAreaRepository extends Repository<LifeArea, UUID> {

  LifeArea saveAndFlush(LifeArea area);

  /** Including soft-deleted ones. */
  Optional<LifeArea> findById(UUID id);

  /** The Member's live Life areas. */
  List<LifeArea> findByMemberIdAndDeletedFalse(UUID memberId);

  /** Every Life area written after this Version, deleted ones included (for the pull). */
  List<LifeArea> findByVersionGreaterThan(long version);
}
