import { addYears } from '@/shared/dates';
import { formatNumber, parseDecimal } from '@/shared/numbers';

/*
 * What the server allows in a Course's Package, its Payments, its Lessons and its Breaks (spec #330
 * "Limits"). Days are `YYYY-MM-DD`; whoever calls says what day `today` is.
 */

/** The most Lessons in a Package or a Payment, already paid for, or owed. */
export const MOST_LESSONS = 100;
const HIGHEST_SUM = 1_000_000;

/**
 * The sum as typed: above 0 and up to 1 000 000 with two decimals, `null` when left blank,
 * `undefined` for any other text.
 */
export function parseSum(text: string): number | null | undefined {
  if (text.trim() === '') return null;
  const sum = parseDecimal(text);
  if (sum === undefined || sum <= 0 || sum > HIGHEST_SUM) return undefined;
  return Number(sum.toFixed(2)) === sum ? sum : undefined;
}

/** The sum as `parseSum` reads it, to fill in its field; blank for none. */
export function sumText(sum: number | null): string {
  return sum === null ? '' : formatNumber(sum);
}

/** Whether a Payment may be recorded for `day`: from a year ago to today. */
export function isPayable(day: string, today: string): boolean {
  return day <= today && day >= addYears(today, -1);
}

/**
 * Whether a Lesson may be added on, or moved to, `day`, or a Break may start on it: from the
 * Course's first day to a year ahead, of a finished one to its last day.
 */
export function isLessonDay(
  day: string,
  { firstDay, finishedDay }: { firstDay: string; finishedDay: string | null },
  today: string,
): boolean {
  return day >= firstDay && day <= (finishedDay ?? addYears(today, 1));
}

/**
 * What is wrong with `day` where `isLessonDay` must hold, as the key of its message; `undefined` for
 * a day it takes.
 */
export function lessonDayError(
  day: string,
  course: { firstDay: string; finishedDay: string | null },
  today: string,
): 'lessons.lessonDayInvalid' | 'lessons.lessonDayFinished' | undefined {
  if (isLessonDay(day, course, today)) return undefined;
  // A finished one: the other Member may have finished it while the sheet was open.
  return course.finishedDay === null ? 'lessons.lessonDayInvalid' : 'lessons.lessonDayFinished';
}

/** Whether a Break from `firstDay` may end on `day`: from its first day to a year ahead. */
export function isBreakEnd(day: string, firstDay: string, today: string): boolean {
  return day >= firstDay && day <= addYears(today, 1);
}

/**
 * The earliest day a new schedule may apply from: today, or the first day of a Course made on a
 * device whose calendar is a day ahead.
 */
export function earliestScheduleDay({ firstDay }: { firstDay: string }, today: string): string {
  return today < firstDay ? firstDay : today;
}

/** Whether a new schedule may apply from `day`: from the earliest one to a year ahead. */
export function isScheduleDay(day: string, course: { firstDay: string }, today: string): boolean {
  return day >= earliestScheduleDay(course, today) && day <= addYears(today, 1);
}
