import { invalidValue, throwIfTooLong } from '@/shared/api';
import { formatNumber, parseDecimal } from '@/shared/numbers';
import { trimmedOrNone } from '@/shared/text';
import type { Ingredient } from './useRecipes';

// What the server takes of a Recipe (`recipes.RecipeFields`), checked here before anything is
// saved, so it can't be rejected later, when the Member has left the screen. Texts in code points.

export const TEXT_MAX = { name: 200, source: 2000, note: 4000 } as const;

export const INGREDIENT_NAME_MAX = 100;
export const UNIT_MAX = 20;
export const REMARK_MAX = 200;
export const STEP_MAX = 4000;

/** Ingredients, and steps, of one Recipe. */
export const ENTRIES_MAX = 100;

/** The largest photo a cover is made from: 20 MB. */
export const COVER_MAX_SIZE = 20 * 1024 * 1024;

/** The photos a cover is made from. Named one by one, so an iPhone gives its HEIC photos as JPEG. */
export const COVER_TYPES = 'image/jpeg,image/png';

export const AMOUNT_MAX = 1_000_000;

/** The least and the most of each whole number. */
export const NUMBER_RANGE = {
  minutes: [1, 10_000],
  servings: [1, 100],
  kcal: [0, 10_000],
  protein: [0, 1000],
} as const;

/** The whole-number fields of a Recipe. */
export type NumberField = keyof typeof NUMBER_RANGE;

/**
 * A whole-number field as the Member typed it: `null` when left empty; throws `value.invalid`, as
 * the server would, for anything it doesn't take.
 */
export function wholeNumber(field: NumberField, text: string): number | null {
  if (text.trim() === '') return null;
  const [least, most] = NUMBER_RANGE[field];
  const value = parseDecimal(text);
  if (value === undefined || !Number.isInteger(value) || value < least || value > most) {
    throw invalidValue(field);
  }
  return value;
}

/** An Ingredient as the Member types it on its sheet. */
export interface IngredientDraft {
  name: string;
  amount: string;
  unit: string;
  remark: string;
}

/** What the sheet starts with: `ingredient`'s own texts, or empty for a new one. */
export function ingredientDraft(ingredient: Ingredient | undefined): IngredientDraft {
  return {
    name: ingredient?.name ?? '',
    amount: amountText(ingredient),
    unit: ingredient?.unit ?? '',
    remark: ingredient?.remark ?? '',
  };
}

/**
 * The Ingredient the sheet says, in place of `before` or new; throws what the server would refuse.
 * An amount left as it was shown stays exactly as stored, even one shown rounded.
 */
export function ingredientOf(
  draft: IngredientDraft,
  before: Ingredient | undefined,
): Omit<Ingredient, 'id'> {
  const name = draft.name.trim();
  const unit = trimmedOrNone(draft.unit);
  const remark = trimmedOrNone(draft.remark);
  throwIfTooLong('name', name, INGREDIENT_NAME_MAX);
  throwIfTooLong('unit', unit ?? '', UNIT_MAX);
  throwIfTooLong('remark', remark ?? '', REMARK_MAX);
  const amount =
    draft.amount === amountText(before) ? (before?.amount ?? null) : amountOf(draft.amount);
  return { name, amount, unit, remark };
}

function amountText(ingredient: Ingredient | undefined): string {
  const amount = ingredient?.amount ?? null;
  return amount === null ? '' : formatNumber(amount);
}

function amountOf(text: string): number | null {
  if (text.trim() === '') return null;
  const amount = parseDecimal(text);
  if (amount === undefined || amount <= 0 || amount > AMOUNT_MAX) throw invalidValue('amount');
  return amount;
}
