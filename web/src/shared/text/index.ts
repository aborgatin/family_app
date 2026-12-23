/** An optional text as saved: trimmed, blank being none (`null`). */
export function trimmedOrNone(text: string): string | null {
  const trimmed = text.trim();
  return trimmed === '' ? null : trimmed;
}

/** Whether `text` is over `max` characters, counted as the server does: code points, an emoji one. */
export function isTooLong(text: string, max: number): boolean {
  return Array.from(text).length > max;
}
