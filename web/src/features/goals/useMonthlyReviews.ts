import { useCallback } from 'react';
import { useSession } from '@/features/auth';
import { throwIfTooLong } from '@/shared/api';
import { useSyncedRows } from '@/shared/sync';
import { trimmedOrNone } from '@/shared/text';
import { inIdOrder, monthlyReviewId } from './goalsRows';

/** The three answers of a Monthly review, as the sync API names them. */
export const REVIEW_ANSWERS = ['worked', 'didnt', 'focus'] as const;
export type ReviewAnswer = (typeof REVIEW_ANSWERS)[number];

/** A Monthly review (GLOSSARY): the Member's three optional answers for one month. */
export interface MonthlyReview {
  id: string;
  memberId: string;
  /** `YYYY-MM`, as written. */
  month: string;
  worked: string | null;
  didnt: string | null;
  focus: string | null;
}

/** The longest answer, in code points (the server's limit). */
const MAX_ANSWER_LENGTH = 2000;

/**
 * The Member's Monthly reviews and answering one: reads the local store and writes through the
 * Outbox (S4), so it works the same offline. One review per month, its id the UUID v5 of the month
 * in the Member's id (sync.md), so every device answers a month in the same row; each answer is
 * saved on its own (Last write wins per field).
 */
export function useMonthlyReviews() {
  const { load, save } = useSyncedRows<MonthlyReview>('monthly_review', inIdOrder);
  const memberId = useSession().session.member?.id;

  /**
   * Saves the `field` answer of `month`'s review (trimmed; blank clears it) and resolves with it
   * as saved, at once, offline too. Over 2000 characters is refused here as the server would
   * (`too_long`).
   */
  const answer = useCallback(
    async (month: string, field: ReviewAnswer, text: string): Promise<string> => {
      const saved = trimmedOrNone(text);
      throwIfTooLong(field, saved ?? '', MAX_ANSWER_LENGTH);
      if (memberId === undefined) throw new Error('No Member logged in');
      await save(monthlyReviewId(memberId, month), { month, [field]: saved });
      return saved ?? '';
    },
    [memberId, save],
  );

  return { load, answer };
}
