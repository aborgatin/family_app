import { byId } from '@/shared/sync';
import type { Lesson } from './courseLessons';
import type { CoursePayment } from './courseRows';

/** One row of a Course's history: what kind it is and what it shows. Every kind has its day. */
export type HistoryEntry =
  | { kind: 'lesson'; day: string; lesson: Lesson }
  | { kind: 'payment'; day: string; payment: CoursePayment };

/**
 * A Course's history, newest day first: its past Lessons, in their own order, and its Payments. On
 * one day a Lesson stands above a Payment.
 */
export function courseHistory(
  past: readonly Lesson[],
  payments: readonly CoursePayment[],
): HistoryEntry[] {
  const entries: HistoryEntry[] = [
    ...past.map((lesson) => ({ kind: 'lesson' as const, day: lesson.day, lesson })),
    ...[...payments]
      .sort(byId)
      .map((payment) => ({ kind: 'payment' as const, day: payment.paidDay, payment })),
  ];
  // The sort is stable, so entries of one day stay as they were put together above.
  return entries.sort((a, b) => (a.day < b.day ? 1 : a.day > b.day ? -1 : 0));
}
