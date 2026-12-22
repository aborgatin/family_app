import type { TFunction } from 'i18next';
import type { Recipe } from './useRecipes';

/** «90 мин», or nothing without minutes. */
export function minutesText(t: TFunction, recipe: Recipe): string | undefined {
  return recipe.minutes === null ? undefined : t('recipes.minutesShort', { n: recipe.minutes });
}

/** «90 мин · Заготовка», what of it there is. */
export function recipeByline(t: TFunction, recipe: Recipe): string | undefined {
  const parts = [minutesText(t, recipe), recipe.makeAhead ? t('recipes.makeAhead') : undefined];
  const byline = parts.filter((part) => part !== undefined).join(' · ');
  return byline === '' ? undefined : byline;
}

/** A link as it reads: the site and the page, «example.com/borsch». */
export function linkText(link: string): string {
  const [address = link] = link.replace(/^https?:\/\/(www\.)?/i, '').split(/[?#]/);
  return address.replace(/\/$/, '');
}
