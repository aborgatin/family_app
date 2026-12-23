package io.github.aborgatin.familyapp.goals;

import io.github.aborgatin.familyapp.sync.NameBasedId;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.UUID;

/**
 * The name-based ids of the Goals rows that exist at most once per something (sync.md "Client
 * UUIDs"), as every device makes them ({@code goalsRows.ts}): an Area rating per Life area and
 * month, a Check-in per Habit and day, a Monthly review per Member and month. A write from the
 * server takes the same id as one from the phone, so both are the same row (spec #167 "Ids for
 * writes").
 */
public final class GoalRowIds {

  private GoalRowIds() {}

  /** An Area rating's id: the month ({@code YYYY-MM}) in its Life area's id. */
  public static UUID areaRating(UUID lifeAreaId, YearMonth month) {
    return NameBasedId.of(lifeAreaId, month.toString());
  }

  /** A Check-in's id: the day ({@code YYYY-MM-DD}) in its Habit's id. */
  public static UUID checkIn(UUID habitId, LocalDate day) {
    return NameBasedId.of(habitId, day.toString());
  }

  /** A Monthly review's id: the month ({@code YYYY-MM}) in its Member's id. */
  public static UUID monthlyReview(UUID memberId, YearMonth month) {
    return NameBasedId.of(memberId, month.toString());
  }
}
