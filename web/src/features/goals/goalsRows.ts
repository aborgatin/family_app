import { byId, nameBasedId } from '@/shared/sync';

/*
 * What the module's synced rows share: the name-based ids every device gives a row that exists at
 * most once per something (sync.md "Client UUIDs"), the order of rows with no order of their own,
 * and the trimmed text a field is saved as.
 */

/** An Area rating's id: the UUID v5 of the month (`YYYY-MM`) in its Life area's id. */
export function areaRatingId(lifeAreaId: string, month: string): string {
  return nameBasedId(lifeAreaId, month);
}

/** A Check-in's id: the UUID v5 of the day (`YYYY-MM-DD`) in its Habit's id. */
export function checkInId(habitId: string, day: string): string {
  return nameBasedId(habitId, day);
}

/** A Monthly review's id: the UUID v5 of the month (`YYYY-MM`) in its Member's id. */
export function monthlyReviewId(memberId: string, month: string): string {
  return nameBasedId(memberId, month);
}

/** The rows by id, so every device agrees: for rows with no order of their own. */
export function inIdOrder<T extends { id: string }>(rows: T[]): T[] {
  return [...rows].sort(byId);
}

/** The rows by creation (`createdAt`), ties by id, so every device agrees: Goals and Habits. */
export function inCreationOrder<T extends { id: string; createdAt: string }>(rows: T[]): T[] {
  return [...rows].sort((a, b) =>
    a.createdAt < b.createdAt ? -1 : a.createdAt > b.createdAt ? 1 : byId(a, b),
  );
}

/** The text as saved: trimmed, blank being none (`null`). */
export function trimmedOrNone(text: string): string | null {
  const trimmed = text.trim();
  return trimmed === '' ? null : trimmed;
}
