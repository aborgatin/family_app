package io.github.aborgatin.familyapp.goals;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.repository.Repository;

/** Goals. No delete methods: they are syncable and deletes are soft (S2). */
interface GoalRepository extends Repository<Goal, UUID> {

  Goal saveAndFlush(Goal goal);

  /** Including soft-deleted ones. */
  Optional<Goal> findById(UUID id);

  /** A Life area's live Goals, of every year. */
  List<Goal> findByLifeAreaIdAndDeletedFalse(UUID lifeAreaId);

  /** The live Goals counting a Habit's Check-ins (FROM_HABIT), of every year. */
  List<Goal> findByHabitIdAndDeletedFalse(UUID habitId);

  /** Every Goal written after this Version, deleted ones included (for the pull). */
  List<Goal> findByVersionGreaterThan(long version);
}
