// How Items and Item history names are compared and sorted; shared by `useItems()` and
// `useItemHistory()`.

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
