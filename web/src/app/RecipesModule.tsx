import { useModuleOn } from '@/features/home';
import { CoverKeeper, RecipeChips } from '@/features/recipes';

/** «Из рецептов» above a Shopping list, for a Member who has the Module «Рецепты» on. */
export function RecipesOnShoppingList({ listId }: { listId: string }) {
  return useModuleOn('recipes') === true ? <RecipeChips listId={listId} /> : null;
}

/** Recipes' covers are fetched ahead only for a Member who has the Module on. */
export function RecipeCovers() {
  return <CoverKeeper on={useModuleOn('recipes') === true} />;
}
