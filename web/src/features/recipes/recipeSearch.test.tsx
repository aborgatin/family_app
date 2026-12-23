import { screen, waitFor } from '@testing-library/react';
import userEvent, { type UserEvent } from '@testing-library/user-event';
import { beforeEach, describe, expect, it } from 'vitest';
import cases from '@/shared/cases/recipeSearch.json';
import { anna, sessionHandler } from '@/test/fixtures';
import { findNavBarButton } from '@/test/navBar';
import { ingredient, recipeRow, recipeRows } from '@/test/recipes';
import { renderApp } from '@/test/renderApp';
import { server } from '@/test/server';
import { syncServer } from '@/test/syncServer';

// Finding a Recipe (spec #218, ticket #252): the search field and the filters «До 30 мин» and
// «Заготовка», the same in both tabs.

beforeEach(() => {
  localStorage.clear();
  document.cookie = 'XSRF-TOKEN=token-from-server';
  server.use(sessionHandler({ bootstrapRequired: false, member: anna }).handler);
  syncServer.seed('recipe', [
    recipeRow('Плов', { favourite: true, minutes: 30, ingredients: [ingredient('Рис')] }),
    ...cases.recipes.map(({ name, ingredients = [], ...fields }) =>
      recipeRow(name, { ...fields, ingredients: ingredients.map((each) => ingredient(each)) }),
    ),
  ]);
});

/** Waits until «Сохранённые» shows these Recipes, by their names. */
async function finding(names: string[]) {
  await waitFor(async () => {
    const rows = await recipeRows('Сохранённые');
    expect(rows.map((row) => row?.replace(/\d+ мин$/, ''))).toEqual(names);
  });
}

async function search(user: UserEvent, text: string) {
  const field = await screen.findByRole('searchbox', { name: 'Поиск' });
  await user.clear(field);
  await user.type(field, text);
}

describe('What is found (the rules Assistants’ list_recipes follows too)', () => {
  it.each(cases.cases)('$name', async ({ search: text, quick, makeAhead, found }) => {
    const user = userEvent.setup();
    renderApp('/recipes');

    if (text !== undefined) await search(user, text);
    if (quick === true) await user.click(await screen.findByRole('button', { name: 'До 30 мин' }));
    if (makeAhead === true) {
      await user.click(await screen.findByRole('button', { name: 'Заготовка' }));
    }

    if (found.length > 0) await finding(found);
    else expect(await screen.findByText('Ничего не нашлось')).toBeInTheDocument();
  });
});

describe('Search', () => {
  it('works offline, and in «Избранные» too, for the same text', async () => {
    const user = userEvent.setup();
    const app = renderApp('/recipes');
    await finding(['Борщ', 'Омлет', 'Котлеты', 'Тефтели', 'Щи']);
    app.unmount();
    renderApp('/recipes', { offline: true });

    await search(user, 'рис');
    await finding(['Тефтели']);
    await user.click(screen.getByRole('radio', { name: 'Избранные' }));

    expect(await screen.findByRole('link', { name: 'Плов 30 мин' })).toBeInTheDocument();
    await search(user, 'борщ');
    expect(await screen.findByText('Ничего не нашлось')).toBeInTheDocument();
    expect(screen.queryByRole('link', { name: 'Плов 30 мин' })).not.toBeInTheDocument();
  });

  it('says when nothing is found, and shows everything again once cleared', async () => {
    const user = userEvent.setup();
    renderApp('/recipes');

    await search(user, 'пицца');
    expect(await screen.findByText('Ничего не нашлось')).toBeInTheDocument();
    expect(screen.queryByText('Сюда попадает всё, что вы сохраняете.')).not.toBeInTheDocument();
    await user.click(screen.getByRole('button', { name: 'Очистить «Поиск»' }));

    await finding(['Борщ', 'Омлет', 'Котлеты', 'Тефтели', 'Щи']);
    await search(user, 'борщ');
    await finding(['Борщ']);
    await user.keyboard('{Escape}');
    await finding(['Борщ', 'Омлет', 'Котлеты', 'Тефтели', 'Щи']);
  });

  it('lets go of the search when a new Recipe is added, so it is in sight', async () => {
    const user = userEvent.setup();
    renderApp('/recipes');
    await search(user, 'борщ');
    await user.click(screen.getByRole('button', { name: 'Заготовка' }));

    await user.click(await findNavBarButton('Новый рецепт'));
    await user.type(await screen.findByLabelText('Название'), 'Сырники{Enter}');

    await finding(['Сырники', 'Борщ', 'Омлет', 'Котлеты', 'Тефтели', 'Щи']);
    expect(screen.getByRole('searchbox', { name: 'Поиск' })).toHaveValue('');
  });
});

describe('Filters', () => {
  it('narrow the list on their own, together, and with the search', async () => {
    const user = userEvent.setup();
    renderApp('/recipes');
    const quick = await screen.findByRole('button', { name: 'До 30 мин' });
    const makeAhead = screen.getByRole('button', { name: 'Заготовка' });
    expect(quick).toHaveAttribute('aria-pressed', 'false');

    // Not «Щи» and «Борщ», which don't say how long they take.
    await user.click(quick);
    expect(quick).toHaveAttribute('aria-pressed', 'true');
    await finding(['Котлеты']);
    await user.click(quick);
    await user.click(makeAhead);
    await finding(['Котлеты', 'Тефтели']);
    await search(user, 'рис');
    await finding(['Тефтели']);
    await user.click(quick);

    expect(await screen.findByText('Ничего не нашлось')).toBeInTheDocument();
  });

  it('aren’t there, nor is the search, while a tab has no Recipes at all', async () => {
    for (const { id, favourite } of syncServer.rows('recipe')) {
      if (favourite === true) syncServer.change('recipe', id, { favourite: false });
    }
    const user = userEvent.setup();
    renderApp('/recipes');
    await screen.findByRole('searchbox', { name: 'Поиск' });

    await user.click(screen.getByRole('radio', { name: 'Избранные' }));

    expect(
      await screen.findByText('Здесь будут рецепты, которые вам понравились.'),
    ).toBeInTheDocument();
    expect(screen.queryByRole('searchbox')).not.toBeInTheDocument();
    expect(screen.queryByRole('group', { name: 'Фильтры' })).not.toBeInTheDocument();
  });
});
