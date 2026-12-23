import { ingredientKey } from '@/shared/ingredientNames';
import type { Recipe } from './useRecipes';

/** What narrows both tabs at once: a Recipe shows when all of it fits. */
export interface RecipeSearch {
  /** As typed; blank fits every Recipe. */
  text: string;
  /** «До 30 мин». */
  quick: boolean;
  /** «Заготовка». */
  makeAhead: boolean;
}

export const NO_SEARCH: RecipeSearch = { text: '', quick: false, makeAhead: false };

const QUICK_MINUTES = 30;

/**
 * Whether the Recipe fits: its name or an Ingredient's contains the text (compared by
 * `ingredientKey`), and it passes every filter on. One without minutes isn't «До 30 мин».
 */
export function fits(recipe: Recipe, { text, quick, makeAhead }: RecipeSearch): boolean {
  if (quick && (recipe.minutes === null || recipe.minutes > QUICK_MINUTES)) return false;
  if (makeAhead && !recipe.makeAhead) return false;
  const key = ingredientKey(text);
  return [recipe, ...recipe.ingredients].some(({ name }) => ingredientKey(name).includes(key));
}
