import { deviceValue } from '@/shared/deviceStorage';

const stored = deviceValue('family-app.recipe-shopping-list');

/** The id of the Shopping list a Recipe last went to from this device; it may be gone since. */
export function readRecipeShoppingList(): string | undefined {
  return stored.read() ?? undefined;
}

/** Keeps the Shopping list for the next Recipe. */
export function storeRecipeShoppingList(listId: string) {
  stored.write(listId);
}
