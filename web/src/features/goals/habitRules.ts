import { dayOf, localDay } from '@/shared/dates';
import { nameBasedId } from '@/shared/sync';

/*
 * The Habit rules (spec #151 "Client-side rules", ticket #160), pure: the Streak, the Check-ins of
 * the current period, the days of the week grid and the Check-in id. Days are `YYYY-MM-DD` as
 * written; weeks start on Monday, months are calendar months.
 */

/** The period a Habit's N times are counted in. */
export const HABIT_PERIODS = ['DAY', 'WEEK', 'MONTH'] as const;
export type HabitPeriod = (typeof HABIT_PERIODS)[number];

/** The most times per period: once a day, seven a week, 28 a month (`habit.target_out_of_range`). */
export const MOST_TIMES: Readonly<Record<HabitPeriod, number>> = { DAY: 1, WEEK: 7, MONTH: 28 };

/** Days a Habit was stopped, `from` to `to` (both included); `to` is `null` while it lasts. */
export interface StoppedPeriod {
  from: string;
  to: string | null;
}

/** What the Streak reads of a Habit. */
export interface StreakHabit {
  period: HabitPeriod;
  timesPerPeriod: number;
  /** The day it was created. */
  createdOn: string;
  stoppedPeriods: readonly StoppedPeriod[];
}

/** The first and last day of the period `day` is in. */
function periodAround(period: HabitPeriod, day: string): { first: string; last: string } {
  const date = localDay(day);
  if (period === 'DAY') return { first: day, last: day };
  if (period === 'WEEK') {
    // getDay(): 0 is Sunday; Monday starts the week.
    const monday = new Date(
      date.getFullYear(),
      date.getMonth(),
      date.getDate() - ((date.getDay() + 6) % 7),
    );
    const sunday = new Date(monday.getFullYear(), monday.getMonth(), monday.getDate() + 6);
    return { first: dayOf(monday), last: dayOf(sunday) };
  }
  return {
    first: dayOf(new Date(date.getFullYear(), date.getMonth(), 1)),
    last: dayOf(new Date(date.getFullYear(), date.getMonth() + 1, 0)),
  };
}

/** The day before `day`. */
function dayBefore(day: string): string {
  const date = localDay(day);
  return dayOf(new Date(date.getFullYear(), date.getMonth(), date.getDate() - 1));
}

/** How many of `checkIns` fall from `first` to `last`. */
function countIn(checkIns: readonly string[], first: string, last: string): number {
  return checkIns.filter((day) => day >= first && day <= last).length;
}

/** Whether the Habit was stopped on any day from `first` to `last` (a stop lasting till `today`). */
function stoppedIn(habit: StreakHabit, first: string, last: string, today: string): boolean {
  return habit.stoppedPeriods.some(({ from, to }) => from <= last && (to ?? today) >= first);
}

/**
 * The Streak (GLOSSARY): how many periods in a row, newest first, the Habit was done its N times.
 * The current period counts once it is done, and is otherwise skipped without breaking it; a
 * period the Habit was stopped in on any day counts neither way; the first period (of the
 * earliest Check-in or of the creation, whichever is earlier) counts only if it was done, like
 * any other, and nothing before it is looked at.
 */
export function streak(habit: StreakHabit, checkIns: readonly string[], today: string): number {
  const earliest = [habit.createdOn, ...checkIns].reduce((a, b) => (b < a ? b : a));
  const start = periodAround(habit.period, earliest).first;
  let count = 0;
  let { first, last } = periodAround(habit.period, today);
  const current = first;
  while (last >= start) {
    const done = countIn(checkIns, first, last) >= habit.timesPerPeriod;
    if (!stoppedIn(habit, first, last, today)) {
      if (done) count += 1;
      else if (first !== current) break;
    }
    ({ first, last } = periodAround(habit.period, dayBefore(first)));
  }
  return count;
}

/** How many Check-ins the Habit has in the period `today` is in: «1 из 2 на этой неделе». */
export function checkInsThisPeriod(
  habit: Pick<StreakHabit, 'period'>,
  checkIns: readonly string[],
  today: string,
): number {
  const { first, last } = periodAround(habit.period, today);
  return countIn(checkIns, first, last);
}

/** The days of the week `day` is in, Monday to Sunday: the week grid's. */
export function weekOf(day: string): string[] {
  const monday = localDay(periodAround('WEEK', day).first);
  return Array.from({ length: 7 }, (_, index) =>
    dayOf(new Date(monday.getFullYear(), monday.getMonth(), monday.getDate() + index)),
  );
}

/**
 * A Check-in's id: the UUID v5 of the day in its Habit's id, the same on every device, so a
 * Habit's day is one row however many devices check it in (sync.md).
 */
export function checkInId(habitId: string, day: string): string {
  return nameBasedId(habitId, day);
}
