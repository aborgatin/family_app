import { useMemo, useState } from 'react';
import { useShoppingLists } from '@/features/lists';
import { ingredientKey } from '@/shared/ingredientNames';
import { upsertRows } from '@/shared/sync';
import { readRecipeShoppingList, storeRecipeShoppingList } from './recipeShoppingList';
import type { Recipe } from './useRecipes';
import { useUsuallyAtHome } from './useUsuallyAtHome';

/** One Ingredient name of a Recipe on the sheet «В покупки». */
export interface SheetIngredient {
  /** Its `ingredientKey`: one per sheet. */
  key: string;
  /** As the Recipe spells it first. */
  name: string;
  /** In «Обычно есть дома», else in «Купить». */
  atHome: boolean;
  /** Already open on the chosen List: there is nothing to tick. */
  open: boolean;
  ticked: boolean;
}

/**
 * «В покупки» (spec #218, ticket #255): a Recipe's names in their two groups, the Shopping list
 * they go to, and adding them. Reads and writes on this device, so it works offline. `undefined`
 * until everything it needs is here.
 */
export function useToShopping(recipe: Recipe) {
  const shopping = useShoppingLists();
  const usuallyAtHome = useUsuallyAtHome();
  const [chosenId, setChosenId] = useState(readRecipeShoppingList);
  /** What the Member ticked or unticked, by key: it stays when the List changes. */
  const [choices, setChoices] = useState<ReadonlyMap<string, boolean>>(new Map());

  return useMemo(() => {
    if (shopping === undefined || usuallyAtHome === undefined) return undefined;
    const { lists } = shopping;
    const list = lists.find(({ id }) => id === chosenId) ?? lists[0];
    const ingredients = distinctNames(recipe).map(([key, name]): SheetIngredient => {
      const atHome = usuallyAtHome.has(name);
      return {
        key,
        name,
        atHome,
        open: list !== undefined && shopping.isOpen(list.id, name),
        ticked: choices.get(key) ?? !atHome,
      };
    });
    const toAdd = ingredients.filter(({ ticked, open }) => ticked && !open);
    return {
      lists,
      /** `undefined` only when the Member sees no Shopping list. */
      list,
      chooseList: setChosenId,
      ingredients,
      tick: ({ key }: SheetIngredient, ticked: boolean) => {
        setChoices((before) => new Map(before).set(key, ticked));
      },
      canAdd: list !== undefined && toAdd.length > 0,
      /**
       * Puts the ticked names on the List and remembers each choice, in one step; resolves with
       * what was added, for the toast.
       */
      add: async () => {
        if (list === undefined) return undefined;
        const learned = ingredients.filter(({ ticked, atHome }) => ticked === atHome);
        await upsertRows([
          ...learned.map(({ name, ticked }) => usuallyAtHome.write(name, !ticked)),
          ...shopping.writes(
            list.id,
            toAdd.map(({ name }) => name),
          ),
        ]);
        storeRecipeShoppingList(list.id);
        return { list: list.name, count: toAdd.length };
      },
    };
  }, [recipe, shopping, usuallyAtHome, chosenId, choices]);
}

/** What `add` resolves with: how many Ingredients went to which List. */
export interface AddedToShopping {
  list: string;
  count: number;
}

/** The Recipe's names in its order, each once: [key, the first spelling]. */
function distinctNames(recipe: Recipe): [key: string, name: string][] {
  const names = new Map<string, string>();
  for (const { name } of recipe.ingredients) {
    const key = ingredientKey(name);
    if (!names.has(key)) names.set(key, name.trim());
  }
  return [...names];
}
