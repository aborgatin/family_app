package io.github.aborgatin.familyapp.goals;

import java.time.YearMonth;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.repository.Repository;

/** Area ratings. No delete methods: they are syncable and deletes are soft (S2). */
interface AreaRatingRepository extends Repository<AreaRating, UUID> {

  AreaRating saveAndFlush(AreaRating rating);

  /** Including soft-deleted ones. */
  Optional<AreaRating> findById(UUID id);

  /** A Life area's live ratings, of every month. */
  List<AreaRating> findByLifeAreaIdAndDeletedFalse(UUID lifeAreaId);

  /** Whether the Member has a live Area rating for the month. */
  boolean existsByMemberIdAndMonthAndDeletedFalse(UUID memberId, YearMonth month);

  /** The Member's live Area ratings of these months. */
  List<AreaRating> findByMemberIdAndMonthInAndDeletedFalse(
      UUID memberId, Collection<YearMonth> months);

  /** Every Area rating written after this Version, deleted ones included (for the pull). */
  List<AreaRating> findByVersionGreaterThan(long version);
}
