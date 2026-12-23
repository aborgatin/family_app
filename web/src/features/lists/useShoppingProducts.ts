import { useMemo } from 'react';
import { sortableTime } from '@/shared/dates';
import { ingredientKey } from '@/shared/ingredientNames';
import { useRows, type RowWrite } from '@/shared/sync';
import { compare } from './itemKeys';
import type { Category, Item, ItemHistoryName, List } from './listTypes';
import { newItemId, sameNamed, tickTime } from './useItems';
import { useLists } from './useLists';

/** The Shopping lists as a Recipe sends its products to them; names compare by `ingredientKey`. */
export interface ShoppingProducts {
  /** Every one the Member sees, their Private ones too, by name. */
  lists: readonly List[];
  /** Whether the List has an open Item with this name. */
  isOpen: (listId: string, name: string) => boolean;
  /**
   * The writes that put these names on the List, for the batch that also saves what else goes with
   * them (`upsertRows`). One already open there is left out, and a bought one is opened again, as
   * when typed by hand; each goes to the Category its name last had in that List, or to none.
   */
  writes: (listId: string, names: readonly string[]) => RowWrite[];
}

/**
 * What a Recipe needs of the Shopping lists (spec #218, ticket #255): the only way in for other
 * features. Reads this device's rows, so it works offline; `undefined` until the first local read.
 */
export function useShoppingProducts(): ShoppingProducts | undefined {
  const { load } = useLists();
  const items = useRows('item') as Item[] | undefined;
  const categories = useRows('category') as Category[] | undefined;
  const history = useRows('item_history') as ItemHistoryName[] | undefined;

  return useMemo(() => {
    if (load.status === 'loading') return undefined;
    if (items === undefined || categories === undefined || history === undefined) return undefined;
    const named = (listId: string, name: string) => sameNamed(items, listId, name, ingredientKey);
    const isOpen = (listId: string, name: string) => {
      const item = named(listId, name);
      // One added here and not pulled back yet has no `done`.
      return item !== undefined && !item.done;
    };
    return {
      lists: load.value.filter((list) => list.kind === 'SHOPPING'),
      isOpen,
      writes: (listId, names) =>
        names
          .filter((name) => !isOpen(listId, name))
          .map((name): RowWrite => {
            const categoryId = lastCategory(listId, name, { items, categories, history });
            const bought = named(listId, name);
            return bought === undefined
              ? {
                  table: 'item',
                  id: newItemId(),
                  fields: { listId, text: name, ...(categoryId !== null && { categoryId }) },
                  local: { placedHereAt: tickTime() },
                }
              : {
                  table: 'item',
                  id: bought.id,
                  fields: { done: false, categoryId },
                  local: { doneById: null, doneAt: null, placedHereAt: tickTime() },
                };
          }),
    };
  }, [load, items, categories, history]);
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
  const [placedHere] = rows.items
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
  const categoryId = (placedHere ?? remembered)?.categoryId ?? null;
  return rows.categories.some((row) => row.id === categoryId && row.listId === listId)
    ? categoryId
    : null;
}
