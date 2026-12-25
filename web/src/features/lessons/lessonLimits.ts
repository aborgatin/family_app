import { parseDecimal } from '@/shared/numbers';

/*
 * What the server allows in a Course's Package and in its Payments (spec #330 "Limits").
 */

/** The most Lessons in a Package or a Payment, already paid for, or owed. */
export const MOST_LESSONS = 100;
const HIGHEST_SUM = 1_000_000;

/** The sum as typed, above 0 and up to 1 000 000 with two decimals; `undefined` for any other. */
export function parseSum(text: string): number | undefined {
  const sum = parseDecimal(text);
  if (sum === undefined || sum <= 0 || sum > HIGHEST_SUM) return undefined;
  return Number(sum.toFixed(2)) === sum ? sum : undefined;
}
