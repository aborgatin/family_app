package io.github.aborgatin.familyapp.goals;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.repository.Repository;

/** Monthly reviews. No delete methods: they are syncable and deletes are soft (S2). */
interface MonthlyReviewRepository extends Repository<MonthlyReview, UUID> {

  MonthlyReview saveAndFlush(MonthlyReview review);

  /** Including soft-deleted ones. */
  Optional<MonthlyReview> findById(UUID id);

  /** Whether the Member has a live review of the month ({@code YYYY-MM}). */
  boolean existsByMemberIdAndMonthAndDeletedFalse(UUID memberId, String month);

  /** Every review written after this Version, deleted ones included (for the pull). */
  List<MonthlyReview> findByVersionGreaterThan(long version);
}
