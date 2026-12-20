package io.github.aborgatin.familyapp.goals;

import io.github.aborgatin.familyapp.error.ApiException;
import io.github.aborgatin.familyapp.error.FieldErrors;
import io.github.aborgatin.familyapp.sync.Operation;
import io.github.aborgatin.familyapp.sync.Outcome;
import io.github.aborgatin.familyapp.sync.SyncRow;
import io.github.aborgatin.familyapp.sync.SyncableTable;
import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

/**
 * The {@code check_in} table of the sync push and pull (spec #151 "Habits", ticket #160): a Habit
 * done on one day. One row per Habit and day, its id derived from both, so every device checks in a
 * day as the same row; unchecking deletes it, checking in again restores it.
 */
@Service
class CheckInService implements SyncableTable {

  private final CheckInRepository checkIns;
  private final HabitRepository habits;
  private final Clock clock;

  CheckInService(CheckInRepository checkIns, HabitRepository habits, Clock clock) {
    this.checkIns = checkIns;
    this.habits = habits;
    this.clock = clock;
  }

  @Override
  public String name() {
    return "check_in";
  }

  /**
   * The id is the client's UUID v5 of the Habit and the day (sync.md). An upsert of an unknown id
   * checks the pusher's Habit in on the day ({@code habitId} and {@code day} required): any past
   * day, and today with a day's leeway in the installation's time zone, never later ({@code
   * check_in.day_out_of_range}); a day already checked in under another id is ignored. An upsert of
   * a known one restores it if it was unchecked; it never changes its Habit or day. A delete
   * unchecks it (soft delete). A Check-in of a deleted Habit is ignored; of another Member's, or of
   * none, {@code goals.not_found}, as is any operation on another Member's Check-in.
   */
  @Override
  public Outcome apply(Operation operation) {
    Optional<CheckIn> existing = checkIns.findById(operation.id());
    if (existing.isPresent() && !existing.get().owner().visibleTo(operation.memberId())) {
      throw Owner.notFound("checkInId", operation.id());
    }
    return switch (operation.type()) {
      case UPSERT -> existing.map(this::restore).orElseGet(() -> create(operation));
      case DELETE ->
          existing.filter(checkIn -> !checkIn.deleted()).map(this::uncheck).orElse(Outcome.IGNORED);
    };
  }

  private Outcome create(Operation operation) {
    FieldErrors errors = new FieldErrors();
    UUID habitId = errors.requiredUuid("habitId", operation.text("habitId"));
    LocalDate day = errors.requiredParsed("day", operation.text("day"), LocalDate::parse);
    errors.throwIfAny();
    Habit habit =
        habits
            .findById(habitId)
            .filter(found -> found.owner().visibleTo(operation.memberId()))
            .orElseThrow(() -> Owner.notFound("habitId", habitId));
    if (habit.deleted()) {
      return Outcome.IGNORED;
    }
    LocalDate latest = InstallationDay.today(clock).plusDays(1);
    if (day.isAfter(latest)) {
      throw new ApiException(HttpStatus.BAD_REQUEST, "check_in.day_out_of_range");
    }
    if (checkIns.existsByHabitIdAndDayAndDeletedFalse(habitId, day)) {
      return Outcome.IGNORED;
    }
    checkIns.saveAndFlush(
        new CheckIn(operation.id(), new Owner(operation.memberId()), habitId, day));
    return Outcome.APPLIED;
  }

  private Outcome restore(CheckIn checkIn) {
    if (!checkIn.deleted()) {
      return Outcome.APPLIED;
    }
    // Unchecked with its Habit's deletion: it stays unchecked.
    if (habits.findById(checkIn.habitId()).map(Habit::deleted).orElse(true)) {
      return Outcome.IGNORED;
    }
    checkIn.restore();
    checkIns.saveAndFlush(checkIn);
    return Outcome.APPLIED;
  }

  private Outcome uncheck(CheckIn checkIn) {
    checkIn.markDeleted();
    checkIns.saveAndFlush(checkIn);
    return Outcome.APPLIED;
  }

  /**
   * Soft-deletes the Habit's Check-ins: called by {@code HabitService} when it deletes the Habit,
   * in the same push. Returns the days they were on.
   */
  List<LocalDate> deleteCheckInsOf(UUID habitId) {
    List<CheckIn> deleted = checkIns.findByHabitIdAndDeletedFalse(habitId);
    deleted.forEach(this::uncheck);
    return deleted.stream().map(CheckIn::day).toList();
  }

  /** Only the Member's own Check-ins: another Member's are left out, not even tombstoned. */
  @Override
  public List<SyncRow> changesSince(long version, UUID memberId) {
    return SyncRow.changes(
        checkIns.findByVersionGreaterThan(version).stream()
            .filter(checkIn -> checkIn.owner().visibleTo(memberId))
            .toList(),
        (checkIn, fields) -> {
          fields.put("memberId", checkIn.owner().memberId());
          fields.put("habitId", checkIn.habitId());
          fields.put("day", checkIn.day().toString());
        });
  }
}
