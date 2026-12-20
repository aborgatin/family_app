package io.github.aborgatin.familyapp.goals;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.repository.Repository;

/** Check-ins. No delete methods: they are syncable and deletes are soft (S2). */
interface CheckInRepository extends Repository<CheckIn, UUID> {

  CheckIn saveAndFlush(CheckIn checkIn);

  /** Including soft-deleted ones. */
  Optional<CheckIn> findById(UUID id);

  /** A Habit's live Check-ins. */
  List<CheckIn> findByHabitIdAndDeletedFalse(UUID habitId);

  /** Whether the Habit has a live Check-in on the day. */
  boolean existsByHabitIdAndDayAndDeletedFalse(UUID habitId, LocalDate day);

  /** The Member's live Check-ins, of every Habit. */
  List<CheckIn> findByMemberIdAndDeletedFalse(UUID memberId);

  /** Every Check-in written after this Version, deleted ones included (for the pull). */
  List<CheckIn> findByVersionGreaterThan(long version);
}
