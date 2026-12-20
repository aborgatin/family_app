import { dayOf, localDay, monthOf, previousMonth } from '@/shared/dates';
import type { StoppedPeriod } from './habitRules';

/** What the summary reads of a Habit. */
interface SummaryHabit {
  id: string;
  /** The day it was created. */
  createdOn: string;
  stoppedPeriods: readonly StoppedPeriod[];
}

/** What «Как прошёл месяц» is computed from: the Member's rows as this device has them. */
export interface SummaryRows<
  A extends { id: string } = { id: string },
  H extends SummaryHabit = SummaryHabit,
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
  /**
   * Each Habit there was by the month's end, in order, with its Check-ins dated in the month; one
   * stopped for the whole month with none is left out.
   */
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
  H extends SummaryHabit,
  G extends { achievedOn: string | null },
>(month: string, rows: SummaryRows<A, H, G>): ReviewSummary<A, H, G> {
  const valueIn = (area: A, of: string) =>
    rows.ratings.find((rating) => rating.lifeAreaId === area.id && rating.month === of)?.value;
  const before = previousMonth(month);
  const inMonth = (day: string) => day.startsWith(`${month}-`);
  // Days as written sort as text; a stop still lasting covers the month's end.
  const first = `${month}-01`;
  const start = localDay(first);
  const last = dayOf(new Date(start.getFullYear(), start.getMonth() + 1, 0));
  const stoppedAllMonth = (habit: H) =>
    habit.stoppedPeriods.some(({ from, to }) => from <= first && (to === null || to >= last));
  return {
    ratings: rows.areas.flatMap((area) => {
      const value = valueIn(area, month);
      if (value === undefined) return [];
      const previous = valueIn(area, before);
      return [{ area, value, change: previous === undefined ? null : value - previous }];
    }),
    habits: rows.habits.flatMap((habit) => {
      if (habit.createdOn.slice(0, 7) > month) return [];
      const checkIns = (rows.checkInDays.get(habit.id) ?? []).filter(inMonth).length;
      return checkIns === 0 && stoppedAllMonth(habit) ? [] : [{ habit, checkIns }];
    }),
    achieved: rows.goals.filter((goal) => goal.achievedOn !== null && inMonth(goal.achievedOn)),
    stepsDone: rows.stepsDoneAt.filter((doneAt) => monthOf(new Date(doneAt)) === month).length,
  };
}
