import { useCallback, useMemo } from 'react';
import { byId, useSyncedRows } from '@/shared/sync';
import type { LifeArea } from './useLifeAreas';

/** An Area rating (GLOSSARY): the Member's 1–10 for one Life area in one month. */
export interface AreaRating {
  id: string;
  memberId: string;
  lifeAreaId: string;
  /** `YYYY-MM`, as written. */
  month: string;
  value: number;
}

function inOrder(ratings: AreaRating[]): AreaRating[] {
  return [...ratings].sort(byId);
}

/** The value of `area`'s rating in `month`, or `null` without one. */
export function valueOf(
  ratings: readonly AreaRating[],
  area: { id: string },
  month: string,
): number | null {
  return ratings.find((r) => r.lifeAreaId === area.id && r.month === month)?.value ?? null;
}

/**
 * The Member's Area ratings and rating a Life area: reads the local store and writes through the
 * Outbox (S4), so it works the same offline. One rating per Life area and month: rating it again
 * changes the value of the same row (only the value is sent), «—» deletes it.
 */
export function useAreaRatings() {
  const { load, save, remove } = useSyncedRows<AreaRating>('area_rating', inOrder);
  const ratings = useMemo(() => (load.status === 'ready' ? load.value : []), [load]);

  /** Rates `area` for `month` (`YYYY-MM`) with `value` 1–10, or takes its rating back (`null`). */
  const rate = useCallback(
    async (area: LifeArea, month: string, value: number | null): Promise<number | null> => {
      const existing = ratings.find((r) => r.lifeAreaId === area.id && r.month === month);
      if (value === null) {
        if (existing !== undefined) await remove(existing.id);
      } else if (existing !== undefined) {
        await save(existing.id, { value });
      } else {
        await save(crypto.randomUUID(), { lifeAreaId: area.id, month, value });
      }
      return value;
    },
    [ratings, remove, save],
  );

  return { load, rate };
}
