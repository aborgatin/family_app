import { generatePath } from 'react-router';

/** The Recipes «Рецепты», from Home. */
export const RECIPES_PATH = '/recipes';

/** The route of a Recipe's own screen. */
export const RECIPE_PATH = '/recipes/:recipeId';

/** The route of a Recipe's form. */
export const RECIPE_EDIT_PATH = '/recipes/:recipeId/edit';

/** The screen of the Recipe `recipeId`. */
export function recipePath(recipeId: string): string {
  return generatePath(RECIPE_PATH, { recipeId });
}

/** The form of the Recipe `recipeId`. */
export function recipeEditPath(recipeId: string): string {
  return generatePath(RECIPE_EDIT_PATH, { recipeId });
}
