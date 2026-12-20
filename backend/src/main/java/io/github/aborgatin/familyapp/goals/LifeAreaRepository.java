package io.github.aborgatin.familyapp.goals;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.repository.Repository;
import org.springframework.lang.Nullable;

/** Life areas. No delete methods: they are syncable and deletes are soft (S2). */
interface LifeAreaRepository extends Repository<LifeArea, UUID> {

  LifeArea saveAndFlush(LifeArea area);

  /** Including soft-deleted ones. */
  Optional<LifeArea> findById(UUID id);

  /**
   * The Life area a Goal or Habit of {@code memberId} is put in: {@code null} for none, and for a
   * deleted one (its Goals and Habits are in «Без сферы»); another Member's, or one that never
   * existed, is {@code goals.not_found}.
   */
  @Nullable
  default UUID liveOrNone(@Nullable UUID lifeAreaId, UUID memberId) {
    if (lifeAreaId == null) {
      return null;
    }
    LifeArea area =
        findById(lifeAreaId)
            .filter(found -> found.owner().visibleTo(memberId))
            .orElseThrow(() -> Owner.notFound("lifeAreaId", lifeAreaId));
    return area.deleted() ? null : lifeAreaId;
  }

  /** Every Life area written after this Version, deleted ones included (for the pull). */
  List<LifeArea> findByVersionGreaterThan(long version);
}
