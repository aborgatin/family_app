// Numbers as the Member reads and types them: a decimal comma.

const DECIMAL = /^-?\d+(?:[.,]\d+)?$/;

/**
 * A number as the Member types it: a decimal comma or point, spaces between digits allowed
 * («1 000,5»); `undefined` for anything else, a blank too.
 */
export function parseDecimal(text: string): number | undefined {
  const compact = text.trim().replace(/(?<=\d)[\s\u00a0\u202f]+(?=\d)/g, '');
  if (!DECIMAL.test(compact)) return undefined;
  return Number(compact.replace(',', '.'));
}

const NUMBER = new Intl.NumberFormat('ru', { maximumFractionDigits: 3 });

/** A number as the Member reads and types it: a decimal comma, up to three decimals («85,5»). */
export function formatNumber(value: number): string {
  return NUMBER.format(value);
}
