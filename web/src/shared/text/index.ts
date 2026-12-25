/** An optional text as saved: trimmed, blank being none (`null`). */
export function trimmedOrNone(text: string): string | null {
  const trimmed = text.trim();
  return trimmed === '' ? null : trimmed;
}

/** `text` with its first letter large: «Декабрь 2026» from «декабрь 2026». */
export function capitalized(text: string): string {
  return text.charAt(0).toUpperCase() + text.slice(1);
}

/** Whether `text` is over `max` characters, counted as the server does: code points, an emoji one. */
export function isTooLong(text: string, max: number): boolean {
  return Array.from(text).length > max;
}

const russian = new Intl.Collator('ru');

/** Orders two names the Russian way, for `sort`: «ё» with «е». */
export function compareNames(a: string, b: string): number {
  return russian.compare(a, b);
}
