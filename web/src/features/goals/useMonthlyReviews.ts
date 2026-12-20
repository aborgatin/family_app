import { useCallback } from 'react';
import { useSession } from '@/features/auth';
import { ApiError } from '@/shared/api';
import { byId, nameBasedId, useSyncedRows } from '@/shared/sync';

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

function inOrder(reviews: MonthlyReview[]): MonthlyReview[] {
  return [...reviews].sort(byId);
}

/**
 * The Member's Monthly reviews and answering one: reads the local store and writes through the
 * Outbox (S4), so it works the same offline. One review per month, its id the UUID v5 of the month
 * in the Member's id (sync.md), so every device answers a month in the same row; each answer is
 * saved on its own (Last write wins per field).
 */
export function useMonthlyReviews() {
  const { load, save } = useSyncedRows<MonthlyReview>('monthly_review', inOrder);
  const memberId = useSession().session.member?.id;

  /**
   * Saves the `field` answer of `month`'s review (trimmed; blank clears it) and resolves with it
   * as saved, at once, offline too. Over 2000 characters is refused here as the server would
   * (`too_long`).
   */
  const answer = useCallback(
    async (month: string, field: ReviewAnswer, text: string): Promise<string> => {
      const trimmed = text.trim();
      if (Array.from(trimmed).length > MAX_ANSWER_LENGTH) {
        throw new ApiError(400, 'validation.failed', { errors: [{ field, code: 'too_long' }] });
      }
      if (memberId === undefined) throw new Error('No Member logged in');
      await save(nameBasedId(memberId, month), {
        month,
        [field]: trimmed === '' ? null : trimmed,
      });
      return trimmed;
    },
    [memberId, save],
  );

  return { load, answer };
}
