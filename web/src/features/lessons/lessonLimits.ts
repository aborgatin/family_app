import { addYears, dayOf } from '@/shared/dates';
import { parseDecimal } from '@/shared/numbers';

/*
 * What the server allows in a Course's Package, its Payments and its Lessons (spec #330 "Limits").
 */

/** The most Lessons in a Package or a Payment, already paid for, or owed. */
export const MOST_LESSONS = 100;
const HIGHEST_SUM = 1_000_000;

/** The sum as typed, above 0 and up to 1 000 000 with two decimals; `undefined` for any other. */
export function parseSum(text: string): number | undefined {
  const sum = parseDecimal(text);
  if (sum === undefined || sum <= 0 || sum > HIGHEST_SUM) return undefined;
  return Number(sum.toFixed(2)) === sum ? sum : undefined;
}

/** Whether a Payment may be recorded for `day` (`YYYY-MM-DD`): from a year ago to today. */
export function isPayable(day: string): boolean {
  const today = dayOf(new Date());
  return day <= today && day >= addYears(today, -1);
}

/**
 * Whether a Lesson may be added on, or moved to, `day` (`YYYY-MM-DD`): from the Course's first day
 * to a year ahead.
 */
export function isLessonDay(day: string, { firstDay }: { firstDay: string }): boolean {
  return day >= firstDay && day <= addYears(dayOf(new Date()), 1);
}

/** The latest day (`YYYY-MM-DD`) a new schedule may apply from: a year after `today`. */
export function latestScheduleDay(today: string): string {
  return addYears(today, 1);
}
