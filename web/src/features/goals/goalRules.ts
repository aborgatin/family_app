// The Goals' pure rules (spec #151 "Client-side rules"), unit-tested in goalRules.test.ts.
import type { GoalSteps } from '@/features/lists';
import { dayParts } from '@/shared/dates';

/**
 * The year the hub shows by default: this year, or next year in December once it has Goals
 * (`years`: the years that have any).
 */
export function hubYear(today: Date, years: ReadonlySet<number>): number {
  const year = today.getFullYear();
  return today.getMonth() === 11 && years.has(year + 1) ? year + 1 : year;
}

/** The month (0-based, November) from which next year takes new Goals: the user's rule after spec #151. */
const NEXT_YEAR_OPENS_IN = 10;

/**
 * The years a new Goal may be for on `today` (the device's date), oldest first: this year, and
 * next year from November 1st, as the server allows (`goal.year_out_of_range`).
 */
export function newGoalYears(today: Date): number[] {
  const year = today.getFullYear();
  return today.getMonth() >= NEXT_YEAR_OPENS_IN ? [year, year + 1] : [year];
}

/** The years the hub's switcher offers: those with Goals (`years`), plus those taking new Goals. */
export function hubYears(today: Date, years: ReadonlySet<number>): number[] {
  return [...new Set([...years, ...newGoalYears(today)])].sort((a, b) => a - b);
}

/** Whether `year` takes a new Goal on `today` (`newGoalYears`). */
export function takesNewGoals(year: number, today: Date): boolean {
  return newGoalYears(today).includes(year);
}

/** The year «Новая цель» starts on while the hub shows `shown`: it, or the nearest that takes one. */
export function newGoalYear(shown: number, today: Date): number {
  const years = newGoalYears(today);
  return Math.min(Math.max(shown, years[0] ?? shown), years.at(-1) ?? shown);
}

/**
 * Whether a Goal of `year` can be carried over to `year + 1` on `today`: when `year + 1` takes a
 * new Goal (`takesNewGoals`), so last year's always, this year's from November, never into a past
 * year.
 */
export function canCarryOver(year: number, today: Date): boolean {
  return takesNewGoals(year + 1, today);
}

/**
 * How far through `year` we are on `today` (the device's date), in percent: for the current year
 * the day of the year over the days in it, a past year 100, a later one 0.
 */
export function yearMarker(year: number, today: Date): number {
  const current = today.getFullYear();
  if (year < current) return 100;
  if (year > current) return 0;
  const dayOfYear =
    Math.round(
      (Date.UTC(current, today.getMonth(), today.getDate()) - Date.UTC(current, 0, 1)) / 86_400_000,
    ) + 1;
  const daysInYear = Math.round(
    (Date.UTC(current + 1, 0, 1) - Date.UTC(current, 0, 1)) / 86_400_000,
  );
  return (100 * dayOfYear) / daysInYear;
}

/** A Number Goal's numbers: from `start` towards `target`, either direction. */
export interface GoalNumbers {
  start: number;
  target: number;
  current: number;
}

/**
 * Number progress in percent: (current − start) / (target − start), clamped to 0–100, so it
 * counts down when the target is below the start.
 */
export function numberProgress({ start, target, current }: GoalNumbers): number {
  const progress = (100 * (current - start)) / (target - start);
  return Math.min(100, Math.max(0, progress));
}

/**
 * By tasks progress in percent: the Goal list's Done items out of all of them, those «Скрыть» hid
 * included; 0 for a Goal list with none.
 */
export function stepsProgress({ done, all }: GoalSteps): number {
  return all === 0 ? 0 : (100 * done) / all;
}

/** How many of a Habit's Check-in `days` (`YYYY-MM-DD`) are dated in `year`. */
export function checkInsIn(year: number, days: readonly string[]): number {
  return days.filter((day) => dayParts(day).year === year).length;
}

/** What a From habit Goal counted: its Habit's Check-ins in its year, out of its target. */
export interface HabitCount {
  counted: number;
  target: number;
}

/** From habit progress in percent: the Check-ins counted out of the target, clamped to 100. */
export function habitProgress({ counted, target }: HabitCount): number {
  return Math.min(100, (100 * counted) / target);
}

const DECIMAL = /^-?\d+(?:[.,]\d+)?$/;

/**
 * A number as the Member types it: a decimal comma or point, spaces between digits allowed
 * («1 000,5»); `undefined` for anything else, a blank too.
 */
export function parseDecimal(text: string): number | undefined {
  const compact = text.trim().replace(/(?<=\d)[\s\u00a0\u202f]+(?=\d)/g, '');
  if (!DECIMAL.test(compact)) return undefined;
  return Number(compact.replace(',', '.'));
}
