package io.github.aborgatin.familyapp.goals;

import java.util.UUID;
import org.springframework.lang.Nullable;
import org.springframework.stereotype.Component;

/**
 * The Life area a write of this module points at, looked up for its Member: the rule shared by Area
 * ratings, Goals and Habits that another Member's Life area, or one that never existed, is {@code
 * goals.not_found} ({@link #visible}), and that a rating deleted with its Life area stays deleted
 * ({@link #deleted}).
 */
@Component
class LiveLifeAreas extends ParentRows<LifeArea> {

  LiveLifeAreas(LifeAreaRepository areas) {
    super(areas::findById, "lifeAreaId");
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
