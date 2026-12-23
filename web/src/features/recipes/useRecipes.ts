import { useCallback, useMemo } from 'react';
import { throwIfTooLong } from '@/shared/api';
import { sortableTime } from '@/shared/dates';
import { isLink } from '@/shared/links';
import { formatNumber } from '@/shared/numbers';
import { byId, flushOutbox, requestSync, upsertRow, useRows, useSyncedRows } from '@/shared/sync';
import { trimmedOrNone } from '@/shared/text';
import { uploadCover } from './coversApi';
import { TEXT_MAX, wholeNumber, type NumberField } from './recipeLimits';

/** One thing a Recipe needs (GLOSSARY "Ingredient"); all but its name optional. */
export interface Ingredient {
  /** Made on the device; tells two of one name apart. */
  id: string;
  name: string;
  amount: number | null;
  unit: string | null;
  remark: string | null;
}

export interface RecipeStep {
  id: string;
  text: string;
}

/** What a Member writes of a Recipe; everything but the name may be missing. */
export interface RecipeContents {
  name: string;
  /** In «Избранные», for both Members; else in «Сохранённые». */
  favourite: boolean;
  minutes: number | null;
  servings: number | null;
  /** In their order; saved as a whole. */
  ingredients: readonly Ingredient[];
  steps: readonly RecipeStep[];
  /** Where it is from: a link, or text (a book page). */
  source: string | null;
  note: string | null;
  /** «Заготовка». */
  makeAhead: boolean;
  /** Estimates per serving, shown with ≈; protein in grams. */
  kcal: number | null;
  protein: number | null;
  /** Names its cover's picture, a new id for each; only an upload (`setCover`) gives one. */
  coverId: string | null;
}

/** A Recipe (GLOSSARY): a dish the Family saved. */
export interface Recipe extends RecipeContents {
  id: string;
  /** Set by the server; until the pull brings it, the moment this device made the Recipe. */
  createdAt: string;
}

/** A Recipe just made here, until the pull brings the server's copy. */
const NOTHING_YET: Omit<RecipeContents, 'name'> = {
  favourite: false,
  minutes: null,
  servings: null,
  ingredients: [],
  steps: [],
  source: null,
  note: null,
  makeAhead: false,
  kcal: null,
  protein: null,
  coverId: null,
};

/** Newest first, ties broken by id. */
function inOrder(recipes: Recipe[]): Recipe[] {
  const time = (recipe: Recipe) => sortableTime(recipe.createdAt);
  return [...recipes].sort((a, b) => time(b).localeCompare(time(a)) || byId(a, b));
}

/** An id made on the device (S3): a new Recipe's, Ingredient's or step's. */
export function newId(): string {
  return crypto.randomUUID();
}

/**
 * Every Recipe and every change to them: the Recipes' only data access. It reads the local store
 * and writes through the Outbox (S4), so it works the same offline. Recipes are the Family's:
 * either Member does all of it. What the server would refuse rejects at once, as it would answer.
 */
export function useRecipes() {
  const { load, save, remove: removeRow } = useSyncedRows<Recipe>('recipe', inOrder);

  /** Saves a new Recipe, with an id from `newId()`, in «Сохранённые»; blank source: none. */
  const add = useCallback(async (id: string, name: string, source: string) => {
    const from = trimmedOrNone(source);
    throwIfTooLong('name', name.trim(), TEXT_MAX.name);
    throwIfTooLong('source', from ?? '', TEXT_MAX.source);
    await upsertRow(
      'recipe',
      id,
      { name: name.trim(), ...(from !== null && { source: from }) },
      {
        ...NOTHING_YET,
        ...(from !== null && { source: from }),
        createdAt: new Date().toISOString(),
      },
    );
  }, []);

  /** Sets a text, trimmed; blank clears an optional one. Resolves with the text as saved. */
  const setText = useCallback(
    async (recipe: Recipe, field: keyof typeof TEXT_MAX, text: string): Promise<string> => {
      const saved = trimmedOrNone(text);
      throwIfTooLong(field, saved ?? '', TEXT_MAX[field]);
      await save(recipe.id, { [field]: saved });
      return saved ?? '';
    },
    [save],
  );

  /** Sets a whole number as typed; blank clears it. Resolves with it as it reads. */
  const setNumber = useCallback(
    async (recipe: Recipe, field: NumberField, text: string): Promise<string> => {
      const saved = wholeNumber(field, text);
      await save(recipe.id, { [field]: saved });
      return saved === null ? '' : formatNumber(saved);
    },
    [save],
  );

  const setMakeAhead = useCallback(
    async (recipe: Recipe, makeAhead: boolean): Promise<boolean> => {
      await save(recipe.id, { makeAhead });
      return makeAhead;
    },
    [save],
  );

  /** «В избранные», or back to «Сохранённые». */
  const setFavourite = useCallback(
    (recipe: Recipe, favourite: boolean) => save(recipe.id, { favourite }),
    [save],
  );

  /** Saves the whole list in its order; nothing when it is what the Recipe already has. */
  const setIngredients = useCallback(
    async (recipe: Recipe, ingredients: readonly Ingredient[]) => {
      if (!sameEntries(recipe.ingredients, ingredients)) await save(recipe.id, { ingredients });
    },
    [save],
  );

  /** Like `setIngredients`, the steps. */
  const setSteps = useCallback(
    async (recipe: Recipe, steps: readonly RecipeStep[]) => {
      if (!sameEntries(recipe.steps, steps)) await save(recipe.id, { steps });
    },
    [save],
  );

  /**
   * Uploads the photo as the cover, in place of any. Online only: it first sends the Outbox, so the
   * Recipe is on the server; rejects with the `ApiError` (`network.unavailable` offline).
   */
  const setCover = useCallback(async (recipe: Recipe, photo: File) => {
    await flushOutbox();
    await uploadCover(recipe.id, photo);
    requestSync();
  }, []);

  const removeCover = useCallback((recipe: Recipe) => save(recipe.id, { coverId: null }), [save]);

  const remove = useCallback((recipe: Recipe) => removeRow(recipe.id), [removeRow]);

  return {
    load,
    add,
    setText,
    setNumber,
    setMakeAhead,
    setFavourite,
    setIngredients,
    setSteps,
    setCover,
    removeCover,
    remove,
  };
}

/**
 * `useRecipes()` with the Recipe of this id picked out: `recipe` is `undefined` while `load` is
 * `loading`, and when the Recipe is unknown or deleted.
 */
export function useRecipe(id: string | undefined) {
  const recipes = useRecipes();
  const { load } = recipes;
  const recipe = load.status === 'ready' ? load.value.find((r) => r.id === id) : undefined;
  return { ...recipes, recipe };
}

/**
 * The ids of the covers Recipes name, sorted; `undefined` until read. The same array until they
 * change, whatever else of a Recipe does.
 */
export function useCoverIds(): readonly string[] | undefined {
  const recipes = useRows('recipe') as unknown as Recipe[] | undefined;
  // As one text, which is equal while the ids are.
  const text = recipes
    ?.flatMap(({ coverId }) => coverId ?? [])
    .sort()
    .join(' ');
  return useMemo(() => (text === '' ? [] : text?.split(' ')), [text]);
}

/** Whether both lists hold the same entries in the same order, whatever order their fields are in. */
function sameEntries<T extends object>(some: readonly T[], others: readonly T[]): boolean {
  const text = (entries: readonly T[]) =>
    JSON.stringify(
      entries.map((entry) => Object.entries(entry).sort(([a], [b]) => (a < b ? -1 : 1))),
    );
  return text(some) === text(others);
}

/** Whether everything but the name and the source is missing. */
function hasOnlyNameAndSource(recipe: Recipe): boolean {
  return (
    recipe.minutes === null &&
    recipe.servings === null &&
    recipe.ingredients.length === 0 &&
    recipe.steps.length === 0 &&
    recipe.note === null &&
    !recipe.makeAhead &&
    recipe.kcal === null &&
    recipe.protein === null &&
    recipe.coverId === null
  );
}

/** Whether it has nothing but its name yet. */
export function isNameOnly(recipe: Recipe): boolean {
  return recipe.source === null && hasOnlyNameAndSource(recipe);
}

/** Whether it is nothing but a name and a link: shown last, under «Не разобраны». */
export function isOnlyLink(recipe: Recipe): boolean {
  return recipe.source !== null && isLink(recipe.source) && hasOnlyNameAndSource(recipe);
}
