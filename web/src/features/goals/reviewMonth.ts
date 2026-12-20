import { monthOf, previousMonth } from '@/shared/dates';

/**
 * Whether `month` can be rated and answered on `today`: the current or the previous month (spec
 * #151).
 */
export function isReviewable(month: string, today: Date): boolean {
  const current = monthOf(today);
  return month === current || month === previousMonth(current);
}

/**
 * The month the Member is asked to rate (spec #151 "Client-side rules"): in days 1–7 the previous
 * month if it has no Area rating (`rated`: the months that have one), otherwise none.
 */
export function monthToRate(today: Date, rated: ReadonlySet<string>): string | undefined {
  const previous = previousMonth(monthOf(today));
  return today.getDate() <= 7 && !rated.has(previous) ? previous : undefined;
}

/**
 * The Monthly review's month by default (spec #151 "Client-side rules"): the month to rate
 * ({@link monthToRate}), otherwise the current month.
 */
export function defaultReviewMonth(today: Date, rated: ReadonlySet<string>): string {
  return monthToRate(today, rated) ?? monthOf(today);
}

/**
 * The months the archive «Итоги» lists, newest first: the current and the previous month, and every
 * month with an Area rating or a Monthly review (`reviewed`).
 */
export function archiveMonths(today: Date, reviewed: Iterable<string>): string[] {
  const current = monthOf(today);
  return [...new Set([current, previousMonth(current), ...reviewed])].sort().reverse();
}
