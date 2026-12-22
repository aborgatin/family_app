/** An optional text as saved: trimmed, blank being none (`null`). */
export function trimmedOrNone(text: string): string | null {
  const trimmed = text.trim();
  return trimmed === '' ? null : trimmed;
}
