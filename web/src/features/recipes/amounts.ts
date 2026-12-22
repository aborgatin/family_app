import { formatNumber } from '@/shared/numbers';
import type { Ingredient } from './useRecipes';

/** How many servings the amounts are stored for, and for how many they are shown. */
export interface Servings {
  stored: number;
  shown: number;
}

/**
 * How finely a rescaled amount is shown, by its unit (lower case, no spaces or full stop): grams
 * and millilitres to whole numbers, kilograms and litres to hundredths. Anything else, an egg or a
 * spoon, to halves.
 */
const STEPS: readonly { units: readonly string[]; perUnit: number }[] = [
  { units: ['г', 'гр', 'грамм', 'грамма', 'граммов', 'g', 'мл', 'ml'], perUnit: 1 },
  { units: ['кг', 'kg', 'л', 'l'], perUnit: 100 },
];
const HALVES = 2;

/**
 * An Ingredient's amount as it reads («7,5», «625 г»), rescaled from the stored servings to those
 * shown; never down to nothing. As stored when they are the same or the Recipe has none. Only for
 * showing: what is rounded here is never saved.
 */
export function amountFor(
  { amount, unit }: Pick<Ingredient, 'amount' | 'unit'>,
  servings: Servings | undefined,
): string | undefined {
  if (amount === null) return unit ?? undefined;
  const shown =
    servings === undefined || servings.stored === servings.shown
      ? amount
      : rounded((amount * servings.shown) / servings.stored, unit);
  // The unit stays on the number's line.
  return [formatNumber(shown), unit]
    .filter((part) => part !== null)
    .join(' ')
    .replaceAll(' ', '\u00a0');
}

function rounded(amount: number, unit: string | null): number {
  const plain = unit?.toLowerCase().replace(/[\s.]/g, '') ?? '';
  const perUnit = STEPS.find(({ units }) => units.includes(plain))?.perUnit ?? HALVES;
  return Math.max(1, Math.round(amount * perUnit)) / perUnit;
}
