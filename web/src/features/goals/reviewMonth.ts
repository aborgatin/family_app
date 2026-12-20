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
 * The Monthly review's month by default (spec #151 "Client-side rules"): in days 1–7 the previous
 * month if it has no Area rating (`rated`: the months that have one), otherwise the current month.
 */
export function defaultReviewMonth(today: Date, rated: ReadonlySet<string>): string {
  const current = monthOf(today);
  const previous = previousMonth(current);
  return today.getDate() <= 7 && !rated.has(previous) ? previous : current;
}

/**
 * The months the archive «Итоги» lists, newest first: the current and the previous month, and every
 * month with an Area rating or a Monthly review (`reviewed`).
 */
export function archiveMonths(today: Date, reviewed: Iterable<string>): string[] {
  const current = monthOf(today);
  return [...new Set([current, previousMonth(current), ...reviewed])].sort().reverse();
}
