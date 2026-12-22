import { screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { beforeEach, describe, expect, it } from 'vitest';
import { liveUpdates } from '@/test/eventSource';
import { anna, moduleChoiceRow, sessionHandler } from '@/test/fixtures';
import { moduleLabels, moduleTile } from '@/test/home';
import { findNavBarButton } from '@/test/navBar';
import { upgradeStoreFrom } from '@/test/olderStore';
import { ingredient, recipeRow, recipeRows, step } from '@/test/recipes';
import { renderApp } from '@/test/renderApp';
import { server } from '@/test/server';
import { reconnect, syncServer } from '@/test/syncServer';

// Recipes «Рецепты» (spec #218, ticket #252): a trial Module with two tabs, «Сохранённые», where
// every new Recipe lands, and «Избранные», and adding one by hand. A Recipe's own screen and its
// form are in recipe.test.tsx, search and filters in recipeSearch.test.tsx.

const UUID = /^[0-9a-f]{8}-[0-9a-f]{4}-4[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$/;

beforeEach(() => {
  localStorage.clear();
  document.cookie = 'XSRF-TOKEN=token-from-server';
  server.use(sessionHandler({ bootstrapRequired: false, member: anna }).handler);
});

function tab(name: string): Promise<HTMLElement> {
  return screen.findByRole('radio', { name });
}

describe('The Module «Рецепты»', () => {
  it('has no tile while a Member has it off, and opens from its tile once turned on', async () => {
    const user = userEvent.setup();
    const app = renderApp('/settings/modules');
    const recipes = await screen.findByRole('switch', { name: 'Рецепты' });
    expect(recipes).not.toBeChecked();
    expect(recipes).toHaveAccessibleDescription('Пробуем');
    await app.router.navigate('/');
    await screen.findByRole('heading', { level: 1, name: 'Семья' });
    expect(await moduleLabels()).not.toContain('Рецепты');

    await app.router.navigate('/settings/modules');
    await user.click(await screen.findByRole('switch', { name: 'Рецепты' }));
    await app.router.navigate('/');
    await screen.findByRole('heading', { level: 1, name: 'Семья' });
    await user.click(await moduleTile('Рецепты'));

    expect(app.location()).toBe('/recipes');
    expect(await screen.findByRole('heading', { level: 1, name: 'Рецепты' })).toBeInTheDocument();
    expect(syncServer.operations('module_choice')).toEqual([
      {
        table: 'module_choice',
        id: moduleChoiceRow('recipes', {}).id,
        op: 'upsert',
        fields: { module: 'recipes', shown: true },
      },
    ]);
  });
});

describe('«Сохранённые»', () => {
  it('lists the Recipes newest first, those that are only a link last, under «Не разобраны»', async () => {
    const link = { source: 'https://example.com/plov' };
    syncServer.seed('recipe', [
      recipeRow('Борщ', { minutes: 90 }),
      recipeRow('Плов по ссылке', link),
      recipeRow('Лазанья со ссылкой и временем', { ...link, minutes: 60 }),
      recipeRow('Щи из книги', { source: 'Книга, стр. 12' }),
      recipeRow('Только название'),
      recipeRow('Рагу по ссылке', link),
    ]);

    renderApp('/recipes');

    expect(await recipeRows('Не разобраны')).toEqual(['Рагу по ссылке', 'Плов по ссылке']);
    expect(await recipeRows('Сохранённые')).toEqual([
      'Только название',
      'Щи из книги',
      'Лазанья со ссылкой и временем60 мин',
      'Борщ90 мин',
    ]);
  });

  it.each([
    ['an Ingredient', { ingredients: [ingredient('Лук')] }],
    ['a step', { steps: [step('Варить')] }],
    ['a note', { note: 'Бабушкин' }],
    ['«Заготовка»', { makeAhead: true }],
    ['servings', { servings: 4 }],
    ['kcal', { kcal: 0 }],
    ['protein', { protein: 0 }],
  ])('keeps a Recipe with a link and %s among the ordinary ones', async (_, fields) => {
    syncServer.seed('recipe', [recipeRow('Плов', { source: 'https://example.com', ...fields })]);

    renderApp('/recipes');

    expect(await screen.findByRole('region', { name: 'Сохранённые' })).toHaveTextContent('Плов');
    expect(screen.queryByRole('region', { name: 'Не разобраны' })).not.toBeInTheDocument();
  });

  it('is empty at first, offering to add a Recipe', async () => {
    const user = userEvent.setup();
    renderApp('/recipes');

    expect(await screen.findByText('Сюда попадает всё, что вы сохраняете.')).toBeInTheDocument();
    await user.click(screen.getByRole('button', { name: 'Добавить рецепт' }));

    expect(await screen.findByRole('dialog', { name: 'Новый рецепт' })).toBeInTheDocument();
  });
});

describe('«Новый рецепт»', () => {
  it('needs only a name, and lands on top of «Сохранённые»', async () => {
    syncServer.seed('recipe', [
      recipeRow('Борщ'),
      recipeRow('Плов', { favourite: true, minutes: 60 }),
    ]);
    const user = userEvent.setup();
    renderApp('/recipes');
    await user.click(await tab('Избранные'));

    await user.click(await findNavBarButton('Новый рецепт'));
    const sheet = await screen.findByRole('dialog', { name: 'Новый рецепт' });
    const done = within(sheet).getByRole('button', { name: 'Готово' });
    expect(done).toBeDisabled();
    await user.type(within(sheet).getByLabelText('Название'), '  Сырники {Enter}');

    await waitFor(async () => {
      expect(await recipeRows('Сохранённые')).toEqual(['Сырники', 'Борщ']);
    });
    await waitFor(() => {
      expect(syncServer.operations('recipe')).toEqual([
        {
          table: 'recipe',
          id: expect.stringMatching(UUID) as string,
          op: 'upsert',
          fields: { name: 'Сырники' },
        },
      ]);
    });
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument();
  });

  it('takes a link too, and then waits under «Не разобраны»', async () => {
    const user = userEvent.setup();
    renderApp('/recipes');
    await user.click(await findNavBarButton('Новый рецепт'));

    await user.type(await screen.findByLabelText('Название'), 'Плов');
    await user.type(screen.getByLabelText('Источник'), ' https://example.com/plov ');
    await user.click(screen.getByRole('button', { name: 'Готово' }));

    expect(await recipeRows('Не разобраны')).toEqual(['Плов']);
    await waitFor(() => {
      expect(syncServer.operations('recipe')[0]?.fields).toEqual({
        name: 'Плов',
        source: 'https://example.com/plov',
      });
    });
  });

  it('refuses a name too long to be saved, leaving the sheet open', async () => {
    const user = userEvent.setup();
    renderApp('/recipes');
    await user.click(await findNavBarButton('Новый рецепт'));
    await user.click(await screen.findByLabelText('Название'));
    await user.paste('щ'.repeat(201));

    await user.click(screen.getByRole('button', { name: 'Готово' }));

    expect(await screen.findByText('Слишком длинно')).toBeInTheDocument();
    expect(screen.getByLabelText('Название')).toBeInvalid();
    expect(syncServer.operations('recipe')).toEqual([]);
  });
});

describe('«Избранные»', () => {
  it('shows the Favourites as pictures with the name and the minutes, and says when there are none', async () => {
    const plov = recipeRow('Плов', { minutes: 60 });
    syncServer.seed('recipe', [recipeRow('Борщ'), plov]);
    const user = userEvent.setup();
    renderApp('/recipes');
    await user.click(await tab('Избранные'));
    expect(
      await screen.findByText('Здесь будут рецепты, которые вам понравились.'),
    ).toBeInTheDocument();

    syncServer.change('recipe', plov.id, { favourite: true });
    (await liveUpdates()).emit('changed', JSON.stringify({ version: syncServer.latestVersion }));

    const grid = await screen.findByRole('list', { name: 'Избранные' });
    const card = within(grid).getByRole('link', { name: 'Плов 60 мин' });
    // The default picture, until covers exist (#253): decoration.
    expect(card.querySelector('svg')).toHaveAttribute('aria-hidden', 'true');
    expect(within(grid).getAllByRole('listitem')).toHaveLength(1);
  });

  it('is still the tab on show when the Member comes back', async () => {
    syncServer.seed('recipe', [recipeRow('Плов', { favourite: true })]);
    const user = userEvent.setup();
    const app = renderApp('/recipes');
    await user.click(await tab('Избранные'));
    app.unmount();

    renderApp('/recipes');

    expect(await tab('Избранные')).toBeChecked();
    expect(await screen.findByRole('list', { name: 'Избранные' })).toHaveTextContent('Плов');
  });
});

describe('Offline', () => {
  it('adds a Recipe that survives a restart with no connection and is sent later', async () => {
    syncServer.seed('recipe', [recipeRow('Борщ')]);
    const user = userEvent.setup();
    const app = renderApp('/recipes');
    expect(await recipeRows('Сохранённые')).toEqual(['Борщ']);
    syncServer.goOffline();

    await user.click(await findNavBarButton('Новый рецепт'));
    await user.type(await screen.findByLabelText('Название'), 'Сырники{Enter}');
    await waitFor(async () => {
      expect(await recipeRows('Сохранённые')).toEqual(['Сырники', 'Борщ']);
    });
    app.unmount();
    renderApp('/recipes', { offline: true });
    expect(await recipeRows('Сохранённые')).toEqual(['Сырники', 'Борщ']);
    expect(syncServer.operations('recipe')).toEqual([]);

    syncServer.goOnline();
    reconnect();
    await waitFor(() => {
      expect(syncServer.rows('recipe')).toHaveLength(2);
    });
  });

  it('upgrades a store from before Recipes, keeping what wasn’t sent and bringing the Recipes', async () => {
    await upgradeStoreFrom(20, async (older) => {
      await older.table('meta').put({ key: 'version', value: 1 });
      await older.table('outbox').add({
        table: 'module_choice',
        id: moduleChoiceRow('trips', {}).id,
        op: 'upsert',
        fields: { module: 'trips', shown: false },
        creates: true,
      });
    });
    syncServer.seed('recipe', [recipeRow('Борщ')]);

    renderApp('/recipes');

    expect(await recipeRows('Сохранённые')).toEqual(['Борщ']);
    await waitFor(() => {
      expect(syncServer.operations('module_choice')).toHaveLength(1);
    });
  });
});
