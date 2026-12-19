package io.github.aborgatin.familyapp.goals;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.repository.Repository;

/** Area ratings. No delete methods: they are syncable and deletes are soft (S2). */
interface AreaRatingRepository extends Repository<AreaRating, UUID> {

  AreaRating saveAndFlush(AreaRating rating);

  /** Including soft-deleted ones. */
  Optional<AreaRating> findById(UUID id);

  /** The live rating of this Life area for this month, if any (at most one: a unique index). */
  Optional<AreaRating> findByLifeAreaIdAndMonthAndDeletedFalse(UUID lifeAreaId, String month);

  /** A Life area's live ratings, of every month. */
  List<AreaRating> findByLifeAreaIdAndDeletedFalse(UUID lifeAreaId);

  /** Every Area rating written after this Version, deleted ones included (for the pull). */
  List<AreaRating> findByVersionGreaterThan(long version);
}
