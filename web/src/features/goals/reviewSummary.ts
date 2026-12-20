import { monthOf, previousMonth } from '@/shared/dates';

/** What «Как прошёл месяц» is computed from: the Member's rows as this device has them. */
export interface SummaryRows<
  A extends { id: string } = { id: string },
  H extends { id: string; createdOn: string } = { id: string; createdOn: string },
  G extends { achievedOn: string | null } = { achievedOn: string | null },
> {
  /** The Life areas, in order. */
  areas: readonly A[];
  ratings: readonly { lifeAreaId: string; month: string; value: number }[];
  /** The Habits, in order. */
  habits: readonly H[];
  /** The days (`YYYY-MM-DD`) each Habit was checked in, by Habit id. */
  checkInDays: ReadonlyMap<string, readonly string[]>;
  /** The Goals, in order. */
  goals: readonly G[];
  /** When each Done Goal list item was done (ms). */
  stepsDoneAt: readonly number[];
}

/** «Как прошёл месяц» of one month. */
export interface ReviewSummary<A, H, G> {
  /**
   * Each Life area rated in the month, in order, with its value and its change against the
   * previous month (`null` when that month has no rating of it).
   */
  ratings: { area: A; value: number; change: number | null }[];
  /** Each Habit there was by the month's end, in order, with its Check-ins dated in the month. */
  habits: { habit: H; checkIns: number }[];
  /** The Goals whose `achievedOn` falls in the month, in order. */
  achieved: G[];
  /** How many Goal list items were done in the month, by the device's calendar. */
  stepsDone: number;
}

/**
 * The summary of `month` (`YYYY-MM`; spec #151 "Monthly review summary"), computed on the device
 * from synced rows.
 */
export function reviewSummary<
  A extends { id: string },
  H extends { id: string; createdOn: string },
  G extends { achievedOn: string | null },
>(month: string, rows: SummaryRows<A, H, G>): ReviewSummary<A, H, G> {
  const valueIn = (area: A, of: string) =>
    rows.ratings.find((rating) => rating.lifeAreaId === area.id && rating.month === of)?.value;
  const before = previousMonth(month);
  const inMonth = (day: string) => day.startsWith(`${month}-`);
  return {
    ratings: rows.areas.flatMap((area) => {
      const value = valueIn(area, month);
      if (value === undefined) return [];
      const previous = valueIn(area, before);
      return [{ area, value, change: previous === undefined ? null : value - previous }];
    }),
    habits: rows.habits
      .filter((habit) => habit.createdOn.slice(0, 7) <= month)
      .map((habit) => ({
        habit,
        checkIns: (rows.checkInDays.get(habit.id) ?? []).filter(inMonth).length,
      })),
    achieved: rows.goals.filter((goal) => goal.achievedOn !== null && inMonth(goal.achievedOn)),
    stepsDone: rows.stepsDoneAt.filter((doneAt) => monthOf(new Date(doneAt)) === month).length,
  };
}
