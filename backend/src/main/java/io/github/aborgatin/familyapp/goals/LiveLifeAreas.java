package io.github.aborgatin.familyapp.goals;

import java.util.UUID;
import org.springframework.lang.Nullable;
import org.springframework.stereotype.Component;

/**
 * The Life area a write of this module points at, looked up for its Member: the rule shared by Area
 * ratings, Goals and Habits that another Member's Life area, or one that never existed, is {@code
 * goals.not_found}.
 */
@Component
class LiveLifeAreas {

  private final LifeAreaRepository areas;

  LiveLifeAreas(LifeAreaRepository areas) {
    this.areas = areas;
  }

  /** The Member's Life area, deleted or not; another Member's, or none, is {@code not_found}. */
  LifeArea visible(UUID lifeAreaId, UUID memberId) {
    return areas
        .findById(lifeAreaId)
        .filter(found -> found.owner().visibleTo(memberId))
        .orElseThrow(() -> Owner.notFound("lifeAreaId", lifeAreaId));
  }

  /**
   * The Life area a Goal or Habit of {@code memberId} is put in: {@code null} for none, and for a
   * deleted one (its Goals and Habits are in «Без сферы»); see {@link #visible} for the rest.
   */
  @Nullable
  UUID liveOrNone(@Nullable UUID lifeAreaId, UUID memberId) {
    if (lifeAreaId == null) {
      return null;
    }
    return visible(lifeAreaId, memberId).deleted() ? null : lifeAreaId;
  }
}
