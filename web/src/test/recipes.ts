import { screen, within } from '@testing-library/react';
import { usuallyAtHomeId } from '@/features/recipes/useUsuallyAtHome';
import { ingredientKey } from '@/shared/ingredientNames';
import { nameBasedId } from '@/shared/sync';
import { fixtureId } from './fixtures';

/*
 * The «Рецепты» fakes (spec #218): `recipe` rows as the pull sends them, and the rows on show.
 */

let recipes = 0;
let entries = 0;

/** What a Recipe with only a name has in its other fields, as the pull sends it. */
export const NAME_ONLY = {
  favourite: false,
  minutes: null as number | null,
  servings: null as number | null,
  ingredients: [] as Record<string, unknown>[],
  steps: [] as Record<string, unknown>[],
  source: null as string | null,
  note: null as string | null,
  makeAhead: false,
  kcal: null as number | null,
  protein: null as number | null,
  coverId: null as string | null,
};

/**
 * A Recipe as the pull sends it: only its name, in «Сохранённые», unless `fields` say otherwise;
 * each made a minute after the one before.
 */
export function recipeRow(name: string, fields: Record<string, unknown> = {}) {
  recipes += 1;
  return {
    id: fixtureId('4ec19e00', recipes),
    name,
    ...NAME_ONLY,
    createdAt: new Date(Date.UTC(2026, 11, 1, 9, recipes)).toISOString(),
    ...fields,
  };
}

/** An Ingredient of a `recipeRow`: only its name unless `fields` say otherwise. */
export function ingredient(name: string, fields: Record<string, unknown> = {}) {
  entries += 1;
  return {
    id: fixtureId('19e60000', entries),
    name,
    amount: null as number | null,
    unit: null as string | null,
    remark: null as string | null,
    ...fields,
  };
}

/** The Ingredients of the tests' «Борщ», one with everything, one without a remark, one without an amount. */
export const onion = ingredient('Лук', { amount: 2, unit: 'шт', remark: 'мелко нарезать' });
export const beef = ingredient('Говядина', { amount: 500, unit: 'г' });
export const salt = ingredient('Соль', { remark: 'по вкусу' });

/**
 * What the Family knows of one name's place in «В покупки», as the pull sends it: its id is the
 * name's own (`ingredientNames.json`), so give one the app makes itself (`usuallyAtHomeId`).
 */
export function atHomeRow(name: string, atHome = true) {
  return { id: usuallyAtHomeId(name), name: ingredientKey(name), atHome };
}

/** That an Item was added for a Recipe (#256), as the pull sends it, under the id every device gives it. */
export function itemRecipeRow(itemId: string, recipeId: string) {
  return { id: nameBasedId(itemId, recipeId), itemId, recipeId };
}

/** A step of a `recipeRow`. */
export function step(text: string) {
  entries += 1;
  return { id: fixtureId('57e90000', entries), text };
}

/** The texts of the links in the region `name` («Сохранённые», «Не разобраны»), top to bottom. */
export async function recipeRows(name: string): Promise<(string | null)[]> {
  const section = await screen.findByRole('region', { name });
  return within(section)
    .getAllByRole('link')
    .map((row) => row.textContent);
}
