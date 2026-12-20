package io.github.aborgatin.familyapp.goals;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.repository.Repository;

/** Habits. No delete methods: they are syncable and deletes are soft (S2). */
interface HabitRepository extends Repository<Habit, UUID> {

  Habit saveAndFlush(Habit habit);

  /** Including soft-deleted ones. */
  Optional<Habit> findById(UUID id);

  /** A Life area's live Habits. */
  List<Habit> findByLifeAreaIdAndDeletedFalse(UUID lifeAreaId);

  /** The Member's live Habits. */
  List<Habit> findByMemberIdAndDeletedFalse(UUID memberId);

  /** Every Habit written after this Version, deleted ones included (for the pull). */
  List<Habit> findByVersionGreaterThan(long version);
}
