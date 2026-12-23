// How Items and Item history names are compared and sorted; shared by `useItems()` and
// `useItemHistory()`.
import { sortableTime } from '@/shared/dates';
import type { Item } from './listTypes';

/**
 * A name as adding by hand and its suggestions compare it: trimmed and lower-cased. A Recipe's
 * Ingredients and the server's Item history compare by `ingredientKey`, which takes ё for е too.
 */
export function normalizedName(name: string): string {
  return name.trim().toLowerCase();
}

/** Ascending; a missing value after every present one. Swap the arguments for descending. */
export function compare(a: string | undefined, b: string | undefined): number {
  if (a === b) return 0;
  if (a === undefined) return 1;
  if (b === undefined) return -1;
  return a < b ? -1 : 1;
}

/**
 * The List's Item named `text` (both by their `keyOf`: trimmed and lower-cased) to add again: an
 * open one if there is one, else the most recently created Done one (one not pulled back yet is
 * newer than every pulled one).
 */
export function sameNamed(
  rows: readonly Item[],
  listId: string,
  text: string,
  keyOf: (name: string) => string = normalizedName,
): Item | undefined {
  const name = keyOf(text);
  const named = rows
    .filter((item) => item.listId === listId && keyOf(item.text) === name)
    .sort(
      (a, b) =>
        compare(sortableTime(b.createdAt), sortableTime(a.createdAt)) || compare(b.id, a.id),
    );
  return named.find((item) => !item.done) ?? named[0];
}
