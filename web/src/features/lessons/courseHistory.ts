import { byId } from '@/shared/sync';
import { compare, type Ended, type Lesson } from './courseLessons';
import type { CourseBreak, CoursePayment } from './courseRows';

/** One row of a Course's history: what kind it is and what it shows. Every kind has its day. */
export type HistoryEntry =
  | { kind: 'lesson'; day: string; lesson: Lesson }
  | { kind: 'payment'; day: string; payment: CoursePayment }
  | { kind: 'break'; day: string; ended: Ended<CourseBreak> };

/**
 * A Course's history, newest day first: its past Lessons, in their own order, its Payments and its
 * ended Breaks, each by its last day. On one day a Break, which ends with the day, stands above a
 * Lesson and a Lesson above a Payment; two Breaks, or two Payments, go by id.
 */
export function courseHistory(
  past: readonly Lesson[],
  payments: readonly CoursePayment[],
  endedBreaks: readonly Ended<CourseBreak>[],
): HistoryEntry[] {
  const entries: HistoryEntry[] = [
    ...[...endedBreaks]
      .sort(byId)
      .map((ended) => ({ kind: 'break' as const, day: ended.lastDay, ended })),
    ...past.map((lesson) => ({ kind: 'lesson' as const, day: lesson.day, lesson })),
    ...[...payments]
      .sort(byId)
      .map((payment) => ({ kind: 'payment' as const, day: payment.paidDay, payment })),
  ];
  // The sort is stable, so entries of one day stay as they were put together above.
  return entries.sort((a, b) => compare(b.day, a.day));
}
