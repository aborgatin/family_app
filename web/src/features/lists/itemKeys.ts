// How Items and Item history names are compared and sorted; shared by `useItems()` and
// `useItemHistory()`.

/** A name as the Item history keys it, and as adding compares Items: trimmed and lower-cased. */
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
