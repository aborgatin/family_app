import { knownCode } from '@/shared/codes';
import { deviceValue } from '@/shared/deviceStorage';

/** The two tabs of «Рецепты»: «Сохранённые» and «Избранные». */
export const RECIPES_TABS = ['saved', 'favourites'] as const;
export type RecipesTab = (typeof RECIPES_TABS)[number];

const stored = deviceValue('family-app.recipes-tab');

/** The tab last open on this device, so coming back from a Recipe finds it; «Сохранённые» first. */
export function readRecipesTab(): RecipesTab {
  return knownCode(RECIPES_TABS, stored.read()) ?? 'saved';
}

/** Keeps the tab for the next visit on this device. */
export function storeRecipesTab(tab: RecipesTab) {
  stored.write(tab);
}
