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

/** The currencies a sum can be in, as their ISO codes. */
export const CURRENCIES = ['EUR', 'RUB'] as const;
export type Currency = (typeof CURRENCIES)[number];

/**
 * A sum of money as the Member reads it: «120 €», «12 500 ₽»; cents only when there are any, then
 * both digits («99,50 €»).
 */
export function formatMoney(sum: number, currency: Currency): string {
  return new Intl.NumberFormat('ru', {
    style: 'currency',
    currency,
    minimumFractionDigits: Number.isInteger(sum) ? 0 : 2,
    maximumFractionDigits: 2,
  }).format(sum);
}

const UNITS = ['megabyte', 'gigabyte'] as const;

/** How large a large file is, a video: «2,4 МБ», «48 МБ», «1 ГБ»; at least «0,1 МБ». */
export function formatFileSize(bytes: number): string {
  let size = Math.max(0.1, bytes / 1024 ** 2);
  let unit = 0;
  // Rounded first, so what would read «1 024 МБ» is «1 ГБ».
  while (unit < UNITS.length - 1 && Math.round(size) >= 1024) {
    size /= 1024;
    unit += 1;
  }
  return new Intl.NumberFormat('ru', {
    style: 'unit',
    unit: UNITS[unit],
    maximumFractionDigits: size < 10 ? 1 : 0,
  }).format(size);
}
