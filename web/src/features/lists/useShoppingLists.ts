import { useMemo } from 'react';
import { sortableTime } from '@/shared/dates';
import { ingredientKey } from '@/shared/ingredientNames';
import { useRows, type RowForget, type RowWrite } from '@/shared/sync';
import { forgetLinks, linkWrite, useItemRecipes } from './itemRecipes';
import { compare } from './itemKeys';
import type { Category, Item, ItemHistoryName, List } from './listTypes';
import { newItemId, placedHere, sameNamed } from './useItems';
import { useLists } from './useLists';

/** The Shopping lists as a Recipe sends its Ingredients to them; names compare by `ingredientKey`. */
export interface ShoppingLists {
  /** Every one the Member sees, their Private ones too, by name. */
  lists: readonly List[];
  /** Whether the List has an open Item with this name. */
  isOpen: (listId: string, name: string) => boolean;
  /** Whether the open Item with this name there is linked to the Recipe. */
  isLinked: (listId: string, name: string, recipeId: string) => boolean;
  /**
   * The writes that put these names on the List for the Recipe, for the batch that also saves what
   * else goes with them (`writeRows`). One already open there stays as it is and is linked to the
   * Recipe; a bought one is opened again, for this Recipe only. Those go to the Category their name
   * last had in that List, or to none.
   */
  writes: (listId: string, recipeId: string, names: readonly string[]) => (RowWrite | RowForget)[];
}

/**
 * What a Recipe needs of the Shopping lists (spec #218, ticket #255): the only way in for other
 * features. Reads this device's rows, so it works offline; `undefined` until the first local read.
 */
export function useShoppingLists(): ShoppingLists | undefined {
  const { load } = useLists();
  const items = useRows('item') as Item[] | undefined;
  const categories = useRows('category') as Category[] | undefined;
  const history = useRows('item_history') as ItemHistoryName[] | undefined;
  const links = useItemRecipes();

  return useMemo(() => {
    if (load.status === 'loading') return undefined;
    if (items === undefined || categories === undefined || history === undefined) return undefined;
    if (links === undefined) return undefined;
    const named = (listId: string, name: string) => sameNamed(items, listId, name, ingredientKey);
    const isOpen = (listId: string, name: string) => {
      const item = named(listId, name);
      // One added here and not pulled back yet has no `done`.
      return item !== undefined && !item.done;
    };
    return {
      lists: load.value.filter((list) => list.kind === 'SHOPPING'),
      isOpen,
      isLinked: (listId, name, recipeId) => {
        const itemId = named(listId, name)?.id;
        return links.some((link) => link.itemId === itemId && link.recipeId === recipeId);
      },
      writes: (listId, recipeId, names) =>
        names.flatMap((name) => {
          const there = named(listId, name);
          if (there !== undefined && !there.done) return [linkWrite(there.id, recipeId)];
          const categoryId = lastCategory(listId, name, { items, categories, history });
          if (there === undefined) {
            const id = newItemId();
            const category = categoryId !== null && { categoryId };
            return [
              {
                table: 'item',
                id,
                fields: { listId, text: name, ...category, typed: false },
                local: placedHere(),
              },
              linkWrite(id, recipeId),
            ];
          }
          return [
            {
              table: 'item',
              id: there.id,
              fields: { done: false, categoryId },
              local: { doneById: null, doneAt: null, ...placedHere() },
              always: { typed: false },
            },
            ...forgetLinks(links, there.id),
            linkWrite(there.id, recipeId),
          ];
        }),
    };
  }, [load, items, categories, history, links]);
}

/**
 * The Category the name last had in the List, `null` for none, one deleted since, or a name never
 * seen there. The server keeps it in the Item history; what this device did and the server's copy
 * doesn't show yet (an Item added, renamed, moved or opened again) is later than that.
 */
function lastCategory(
  listId: string,
  name: string,
  rows: { items: Item[]; categories: Category[]; history: ItemHistoryName[] },
): string | null {
  const key = ingredientKey(name);
  const [placed] = rows.items
    .filter(
      (item) =>
        item.listId === listId &&
        item.placedHereAt !== undefined &&
        ingredientKey(item.text) === key,
    )
    .sort((a, b) => (b.placedHereAt ?? 0) - (a.placedHereAt ?? 0));
  const [remembered] = rows.history
    .filter((row) => row.listId === listId && ingredientKey(row.name) === key)
    .sort((a, b) => compare(sortableTime(b.lastUsedAt), sortableTime(a.lastUsedAt)));
  const categoryId = (placed ?? remembered)?.categoryId ?? null;
  return rows.categories.some((row) => row.id === categoryId && row.listId === listId)
    ? categoryId
    : null;
}
