import { useCallback, useMemo } from 'react';
import { byId, nameBasedId, useSyncedRows } from '@/shared/sync';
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

/** The rating of `area` in `month`, if it has one. */
function ratingOf(ratings: readonly AreaRating[], area: { id: string }, month: string) {
  return ratings.find((r) => r.lifeAreaId === area.id && r.month === month);
}

/** The value of `area`'s rating in `month`, or `null` without one. */
export function valueOf(
  ratings: readonly AreaRating[],
  area: { id: string },
  month: string,
): number | null {
  return ratingOf(ratings, area, month)?.value ?? null;
}

/**
 * An Area rating's id: the UUID v5 of the month in its Life area's id, the same on every device,
 * so a Life area's month is one row however many devices rate it (sync.md).
 */
function areaRatingId(lifeAreaId: string, month: string): string {
  return nameBasedId(lifeAreaId, month);
}

/**
 * The Member's Area ratings and rating a Life area: reads the local store and writes through the
 * Outbox (S4), so it works the same offline. One rating per Life area and month, its id from both:
 * rating it again changes the value of the same row, «—» deletes it, and rating after that
 * restores it.
 */
export function useAreaRatings() {
  const { load, save, remove } = useSyncedRows<AreaRating>('area_rating', inOrder);
  const ratings = useMemo(() => (load.status === 'ready' ? load.value : []), [load]);

  /** Rates `area` for `month` (`YYYY-MM`) with `value` 1–10, or takes its rating back (`null`). */
  const rate = useCallback(
    async (area: LifeArea, month: string, value: number | null): Promise<number | null> => {
      const id = areaRatingId(area.id, month);
      if (value !== null) {
        await save(id, { lifeAreaId: area.id, month, value });
      } else if (ratingOf(ratings, area, month) !== undefined) {
        await remove(id);
      }
      return value;
    },
    [ratings, remove, save],
  );

  return { load, rate };
}
