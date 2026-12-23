import { useCallback, useMemo } from 'react';
import { ingredientKey } from '@/shared/ingredientNames';
import {
  nameBasedId,
  useRows,
  writeRows,
  type RowDelete,
  type RowForget,
  type RowWrite,
} from '@/shared/sync';
import { sameNamed } from './itemKeys';
import type { Item } from './listTypes';

const TABLE = 'item_recipe';

/**
 * That an Item of a Shopping list was added for a Recipe (#256), as the local store keeps it. A row
 * whose Item isn't here (deleted on this device) means nothing.
 */
export interface ItemRecipe {
  id: string;
  itemId: string;
  recipeId: string;
}

/** What × on a Recipe's chip took back, for «Отменить». */
export interface TakenBack {
  recipeId: string;
  /** The Items that went, as they were. */
  items: readonly Item[];
  /** Every Item that was the Recipe's, the ones that stayed too. */
  itemIds: readonly string[];
}

/** The Recipes the open Items of a Shopping list were added for, and taking those Items back. */
export interface RecipesOnList {
  /** The Recipes with an open Item on the List, without deleted ones. */
  recipeIds: ReadonlySet<string>;
  /**
   * ×: the Recipe's open Items are no longer its own, and those there only for it go; one another
   * Recipe (not a deleted one) needs too, one a Member typed and a bought one stay. Resolves with
   * what to `restore`.
   */
  takeBack: (recipeId: string) => Promise<TakenBack>;
  /**
   * «Отменить»: the Items and the Recipe's chip as they were. A name asked for again meanwhile is
   * not there twice: its new Item gets the link, unless that would lose a Description.
   */
  restore: (taken: TakenBack) => Promise<void>;
}

/**
 * The write that links the Item to the Recipe, under the id every device gives it (sync.md "Client
 * UUIDs"). Always sent: the other Member may have taken it back a moment ago.
 */
export function linkWrite(itemId: string, recipeId: string): RowWrite {
  return {
    table: TABLE,
    id: nameBasedId(itemId, recipeId),
    fields: {},
    always: { itemId, recipeId },
  };
}

/**
 * The Item is added again after it was bought: what it was bought for is over. The server drops its
 * links itself, unless it was open there all along, so they go here only.
 */
export function forgetLinks(links: readonly ItemRecipe[], itemId: string): RowForget[] {
  return links
    .filter((link) => link.itemId === itemId)
    .map(({ id }) => ({ table: TABLE, id, hereOnly: true }));
}

/** Every link this device has; `undefined` until the first local read. */
export function useItemRecipes(): ItemRecipe[] | undefined {
  return useRows(TABLE) as ItemRecipe[] | undefined;
}

/**
 * «Из рецептов» of one Shopping list, by Recipe ids: this feature knows nothing else of Recipes.
 * `savedIds` are the Recipes there are (keep the array while they are the same): a link to a
 * deleted one keeps no Item on the List. Reads and writes on this device, so it works offline;
 * `undefined` until the first local read.
 *
 * × sends only that the links are gone. An Item is taken off this device's copy when nothing here
 * says it is there for another reason, but the server has the last word: it also knows what the
 * other Member did meanwhile, and sends back an Item that stays (`lists.ItemRecipeService`).
 */
export function useRecipesOnList(
  listId: string,
  savedIds: readonly string[],
): RecipesOnList | undefined {
  const items = useRows('item') as Item[] | undefined;
  const links = useItemRecipes();

  const open = useMemo(
    () =>
      items === undefined || links === undefined
        ? undefined
        : openLinks(
            items.filter((item) => item.listId === listId && !item.done),
            links.filter(({ recipeId }) => savedIds.includes(recipeId)),
          ),
    [items, links, listId, savedIds],
  );

  const takeBack = useCallback(
    async (recipeId: string): Promise<TakenBack> => {
      const its = (open ?? []).filter(({ recipeIds }) => recipeIds.includes(recipeId));
      const gone = its
        // Absent: added here by hand, or pulled before it was kept.
        .filter(({ item, recipeIds }) => item.typed === false && recipeIds.length === 1)
        .map(({ item }) => item);
      await writeRows([
        ...its.map(({ item }): RowDelete => ({
          table: TABLE,
          id: nameBasedId(item.id, recipeId),
          delete: true,
        })),
        ...gone.map(({ id }): RowForget => ({ table: 'item', id, hereOnly: true })),
      ]);
      return { recipeId, items: gone, itemIds: its.map(({ item }) => item.id) };
    },
    [open],
  );

  const restore = useCallback(
    async (taken: TakenBack): Promise<void> => {
      const here = new Set(items?.map(({ id }) => id));
      const instead = new Map<string, string>();
      for (const { id, text, description } of taken.items) {
        const again = sameNamed(items ?? [], listId, text, ingredientKey);
        if (again !== undefined && !again.done && !description) instead.set(id, again.id);
      }
      await writeRows([
        ...taken.items
          // One the server sent back meanwhile, for another reason, is as it should be.
          .filter(({ id }) => !here.has(id) && !instead.has(id))
          .map(({ id, ...row }): RowWrite => ({
            table: 'item',
            id,
            fields: { typed: false },
            local: row,
          })),
        ...taken.itemIds.map((itemId) => linkWrite(instead.get(itemId) ?? itemId, taken.recipeId)),
      ]);
    },
    [items, listId],
  );

  return useMemo(
    () =>
      open === undefined
        ? undefined
        : {
            recipeIds: new Set(open.flatMap(({ recipeIds }) => recipeIds)),
            takeBack,
            restore,
          },
    [open, takeBack, restore],
  );
}

/** Each of these Items with the Recipes it is linked to. */
function openLinks(items: readonly Item[], links: readonly ItemRecipe[]) {
  const recipesOf = new Map<string, string[]>();
  for (const { itemId, recipeId } of links) {
    recipesOf.set(itemId, [...(recipesOf.get(itemId) ?? []), recipeId]);
  }
  return items.map((item) => ({ item, recipeIds: recipesOf.get(item.id) ?? [] }));
}
