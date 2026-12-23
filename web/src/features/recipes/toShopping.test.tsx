import { screen, waitFor, within } from '@testing-library/react';
import userEvent, { type UserEvent } from '@testing-library/user-event';
import { beforeEach, describe, expect, it } from 'vitest';
import {
  anna,
  categoryRow,
  itemHistoryRow,
  itemRow,
  listRow,
  sessionHandler,
} from '@/test/fixtures';
import toShoppingCases from '@/shared/cases/toShopping.json';
import { ingredientKey } from '@/shared/ingredientNames';
import { upgradeStoreFrom } from '@/test/olderStore';
import { atHomeRow, beef, ingredient, itemRecipeRow, onion, recipeRow, salt } from '@/test/recipes';
import { renderApp } from '@/test/renderApp';
import { server } from '@/test/server';
import { announceChanges, reconnect, syncServer } from '@/test/syncServer';

// «В покупки» on a Recipe (spec #218, ticket #255): the sheet with «Купить» and «Обычно есть дома»,
// what adding remembers, and the Category each Ingredient lands in.

const groceries = listRow(1, 'Супермаркет', 'SHOPPING');
const market = listRow(2, 'Рынок', 'SHOPPING');
const secret = listRow(3, 'Подарки', 'SHOPPING', { visibility: 'PRIVATE' });
const chores = listRow(4, 'Дела', 'TODO');

const borsch = recipeRow('Борщ', { ingredients: [onion, beef, salt] });

let rows = 0;

/** An Item of Супермаркет, unless `fields` say otherwise. */
function item(text: string, fields: Record<string, unknown> = {}) {
  rows += 1;
  return itemRow(rows, groceries.id, text, fields);
}

function category(name: string) {
  rows += 1;
  return categoryRow(rows, groceries.id, name, rows);
}

/** What the server remembers of a name in a List. */
function history(name: string, categoryId: string | null, listId = groceries.id) {
  rows += 1;
  return itemHistoryRow(rows, listId, name, { categoryId });
}

beforeEach(() => {
  localStorage.clear();
  document.cookie = 'XSRF-TOKEN=token-from-server';
  server.use(sessionHandler({ bootstrapRequired: false, member: anna }).handler);
  syncServer.seed('recipe', [borsch]);
  syncServer.seed('usually_at_home', [atHomeRow('Соль')]);
});

async function openSheet(user: UserEvent) {
  await user.click(await screen.findByRole('button', { name: 'В покупки' }));
  const sheet = await screen.findByRole('dialog', { name: 'В покупки' });
  await waitFor(() => {
    expect(within(sheet).queryByText('Загрузка…')).not.toBeInTheDocument();
  });
  return sheet;
}

/** Opens the Recipe and its sheet. */
async function start(recipe = borsch) {
  const user = userEvent.setup();
  const app = renderApp(`/recipes/${recipe.id}`);
  return { user, app, sheet: await openSheet(user) };
}

function tick(name: string) {
  return screen.findByRole('checkbox', { name });
}

/** The names in the group «Купить» or «Обычно есть дома», top to bottom, ticked ones with ✓. */
function names(group: string) {
  return within(screen.getByRole('region', { name: group }))
    .queryAllByRole<HTMLInputElement>('checkbox')
    .map((box) => `${box.checked ? '✓ ' : ''}${box.labels?.[0]?.textContent ?? ''}`);
}

async function showAtHome(user: UserEvent) {
  await user.click(await screen.findByRole('button', { name: 'Показать' }));
}

async function add(user: UserEvent) {
  await user.click(screen.getByRole('button', { name: 'Добавить' }));
  await waitFor(() => {
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument();
  });
}

/** The Items pushed, each with the fields it was sent with. */
async function pushedItems(count: number) {
  await waitFor(() => {
    expect(syncServer.operations('item')).toHaveLength(count);
  });
  return syncServer.operations('item').map(({ fields }) => fields);
}

describe('The sheet «В покупки»', () => {
  it('adds what is ticked, names only, and says so', async () => {
    syncServer.seed('list', [groceries, chores]);
    const { user, sheet } = await start();

    expect(names('Купить')).toEqual(['✓ Лук', '✓ Говядина']);
    expect(within(sheet).queryByText('Соль')).not.toBeInTheDocument();
    for (const amount of [/мелко/, /500/, /2 шт/]) {
      expect(within(sheet).queryByText(amount)).not.toBeInTheDocument();
    }
    await user.click(await tick('Говядина'));
    await add(user);

    expect(await screen.findByText('Добавлено в «Супермаркет»: 1 продукт')).toBeInTheDocument();
    expect(await pushedItems(1)).toEqual([{ listId: groceries.id, text: 'Лук', typed: false }]);
  });

  it('keeps «Обычно есть дома» collapsed and unticked', async () => {
    syncServer.seed('list', [groceries]);
    const { user } = await start();

    expect(names('Обычно есть дома')).toEqual([]);
    await showAtHome(user);

    expect(names('Обычно есть дома')).toEqual(['Соль']);
    await user.click(screen.getByRole('button', { name: 'Скрыть' }));
    expect(names('Обычно есть дома')).toEqual([]);
  });

  it('shows a name the Recipe has twice once, whatever its case, ё or spaces', async () => {
    syncServer.seed('list', [groceries]);
    const recipe = recipeRow('Салат', {
      ingredients: [ingredient('Свёкла'), ingredient('Лук'), ingredient('СВЕКЛА ')],
    });
    syncServer.seed('recipe', [recipe]);
    const { user } = await start(recipe);

    expect(names('Купить')).toEqual(['✓ Свёкла', '✓ Лук']);
    await add(user);
    expect((await pushedItems(2)).map((fields) => fields?.text)).toEqual(['Свёкла', 'Лук']);
  });

  it('is not offered on a Recipe without Ingredients', async () => {
    const recipe = recipeRow('Щи', { servings: 4 });
    syncServer.seed('recipe', [recipe]);
    renderApp(`/recipes/${recipe.id}`);

    expect(await screen.findByRole('button', { name: 'В избранные' })).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'В покупки' })).not.toBeInTheDocument();
  });

  it('says so with no Shopping list at all, and has nothing to add', async () => {
    syncServer.seed('list', [chores]);
    const { sheet } = await start();

    expect(within(sheet).getByText(/Списка покупок пока нет/)).toBeInTheDocument();
    expect(within(sheet).getByRole('button', { name: 'Добавить' })).toBeDisabled();
  });
});

describe('The Shopping list the Ingredients go to', () => {
  it('is asked for first, then is the one a Recipe last went to, a Private one too', async () => {
    syncServer.seed('list', [groceries, market, secret, chores]);
    const { user, app, sheet } = await start();
    const chooser = await screen.findByRole('combobox', { name: 'Список' });
    expect(chooser).toHaveDisplayValue('Не выбран');
    expect(within(sheet).getByText('Выберите, куда добавить продукты.')).toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Добавить' })).toBeDisabled();

    await user.selectOptions(chooser, 'Рынок');
    expect(screen.getByRole('button', { name: 'Добавить' })).toBeEnabled();
    expect(within(sheet).queryByText('Выберите, куда добавить продукты.')).not.toBeInTheDocument();
    expect(
      within(chooser)
        .getAllByRole('option')
        .map((option) => option.textContent),
    ).toEqual(['Подарки', 'Рынок', 'Супермаркет']);

    await user.click(screen.getByRole('button', { name: 'Отмена' }));
    await openSheet(user);
    // Only adding chooses it for next time.
    expect(screen.getByRole('combobox', { name: 'Список' })).toHaveDisplayValue('Не выбран');
    await user.selectOptions(screen.getByRole('combobox', { name: 'Список' }), 'Рынок');
    await add(user);
    expect((await pushedItems(2)).map((fields) => fields?.listId)).toEqual([market.id, market.id]);
    app.unmount();

    await start();
    expect(screen.getByRole('combobox', { name: 'Список' })).toHaveDisplayValue('Рынок');

    syncServer.change('list', market.id, 'deleted');
    await announceChanges();
    await waitFor(() => {
      expect(screen.getByRole('combobox', { name: 'Список' })).toHaveDisplayValue('Не выбран');
    });
    expect(screen.getByRole('button', { name: 'Добавить' })).toBeDisabled();
  });

  it('is not asked for when there is only one', async () => {
    syncServer.seed('list', [groceries, chores]);
    await start();

    expect(screen.getByRole('combobox', { name: 'Список' })).toHaveDisplayValue('Супермаркет');
    expect(screen.getByRole('button', { name: 'Добавить' })).toBeEnabled();
  });

  it('is not needed to remember that all of it is usually at home', async () => {
    syncServer.seed('list', [groceries, market]);
    const { user } = await start();
    await user.click(await tick('Лук'));
    // The beef would still go somewhere.
    expect(screen.getByRole('button', { name: 'Добавить' })).toBeDisabled();
    await user.click(await tick('Говядина'));

    await user.click(screen.getByRole('button', { name: 'Готово' }));

    await waitFor(() => {
      expect(syncServer.row('usually_at_home', atHomeRow('Лук').id)).toEqual(atHomeRow('Лук'));
    });
    expect(syncServer.operations('item')).toEqual([]);
  });

  it('gets no name twice: the sheet shows what is open on it, and follows the List', async () => {
    syncServer.seed('list', [groceries, market]);
    syncServer.seed('item', [
      item('  ЛУК', { listId: market.id }),
      item('соль', { listId: market.id }),
      item('Говядина', { listId: market.id, done: true }),
      item('Говядина', { listId: groceries.id }),
    ]);
    const { user, sheet } = await start();
    await user.selectOptions(screen.getByRole('combobox', { name: 'Список' }), 'Рынок');

    // Рынок: the onion is open there, the beef was bought.
    expect(names('Купить')).toEqual(['✓ Говядина']);
    expect(within(sheet).getByText('уже в списке')).toBeInTheDocument();
    expect(screen.queryByRole('checkbox', { name: 'Лук' })).not.toBeInTheDocument();
    expect(within(sheet).getByText('Лук')).toBeInTheDocument();
    await showAtHome(user);
    expect(within(sheet).getAllByText('уже в списке')).toHaveLength(2);

    await user.selectOptions(screen.getByRole('combobox', { name: 'Список' }), 'Супермаркет');

    expect(names('Купить')).toEqual(['✓ Лук']);
    expect(names('Обычно есть дома')).toEqual(['Соль']);
    await add(user);
    expect(await pushedItems(1)).toEqual([{ listId: groceries.id, text: 'Лук', typed: false }]);
  });

  it('opens a bought Item of the name again, as adding by hand does', async () => {
    const dairy = category('Молочное');
    const bought = item('творог', {
      categoryId: null,
      done: true,
    });
    const recipe = recipeRow('Сырники', { ingredients: [ingredient('Творог')] });
    syncServer.seed('recipe', [recipe]);
    syncServer.seed('list', [groceries]);
    syncServer.seed('category', [dairy]);
    syncServer.seed('item', [bought]);
    syncServer.seed('item_history', [history('творог', dairy.id)]);
    const { user } = await start(recipe);

    await add(user);

    expect(await pushedItems(1)).toEqual([{ done: false, categoryId: dairy.id, typed: false }]);
    expect(syncServer.operations('item')[0]?.id).toBe(bought.id);
  });
});

interface ShoppingCase {
  name: string;
  ingredients: string[];
  usuallyAtHome?: string[];
  past?: { name: string; category?: string }[];
  list?: { name: string; category?: string; done?: boolean }[];
  names?: string[];
  added: { name: string; opened?: string; category?: string }[];
  open?: string[];
  atHome?: string[];
}

describe('What goes on the List (the rules Assistants’ add_recipe_to_shopping follows too)', () => {
  it.each(toShoppingCases.cases as ShoppingCase[])('$name', async (rule) => {
    const categories = new Map(['Овощи', 'Молочное'].map((name) => [name, category(name)]));
    const categoryId = (name: string | undefined) => categories.get(name ?? '')?.id ?? null;
    const { past = [], list = [], usuallyAtHome = [], names: told } = rule;
    const recipe = recipeRow('Обед', { ingredients: rule.ingredients.map((n) => ingredient(n)) });
    const onList = list.map((row) =>
      item(row.name, { categoryId: categoryId(row.category), done: row.done === true }),
    );
    // The server remembers a name's last Category once, whatever Item had it.
    const remembered = new Map([...past, ...list].map((row) => [ingredientKey(row.name), row]));
    syncServer.seed('recipe', [recipe]);
    syncServer.seed('list', [groceries]);
    syncServer.seed('category', [...categories.values()]);
    if (onList.length > 0) syncServer.seed('item', onList);
    for (const row of remembered.values()) {
      syncServer.seed('item_history', [history(row.name, categoryId(row.category))]);
    }
    syncServer.change('usually_at_home', atHomeRow('Соль').id, { atHome: false });
    for (const name of usuallyAtHome) syncServer.seed('usually_at_home', [atHomeRow(name)]);
    const { user } = await start(recipe);
    if (told !== undefined) {
      if (usuallyAtHome.length > 0) await showAtHome(user);
      for (const box of screen.getAllByRole<HTMLInputElement>('checkbox')) {
        const wanted = told.includes(box.labels?.[0]?.textContent ?? '');
        if (box.checked !== wanted) await user.click(box);
      }
    }

    await add(user);

    const expected = [
      ...rule.added.map(({ name, opened, category: into }) => ({
        text: opened ?? name,
        categoryId: categoryId(into),
        typed: false,
      })),
      ...(rule.open ?? []).map((name) => {
        const there = onList.find(({ text }) => ingredientKey(text) === ingredientKey(name));
        return { text: there?.text, categoryId: there?.categoryId, typed: true };
      }),
    ];
    await waitFor(() => {
      expect(syncServer.rows('item_recipe')).toHaveLength(expected.length);
    });
    const linked = syncServer.rows('item_recipe').map(({ itemId }) => {
      const row = syncServer.row('item', String(itemId));
      expect(row?.done ?? false).toBe(false);
      return { text: row?.text, categoryId: row?.categoryId ?? null, typed: row?.typed };
    });
    expect(linked).toEqual(expect.arrayContaining(expected));
    // Nothing else came on the List.
    expect(syncServer.rows('item')).toHaveLength(
      onList.length + rule.added.filter(({ opened }) => opened === undefined).length,
    );
  });
});

describe('What the List remembers of the Recipe', () => {
  const plov = recipeRow('Плов', { ingredients: [ingredient('Лук'), ingredient('Рис')] });

  /** The names of the Items linked to the Recipe, and whether each is typed. */
  function linkedTo(recipe: { id: string }) {
    return syncServer
      .rows('item_recipe')
      .filter(({ recipeId }) => recipeId === recipe.id)
      .map(({ itemId }) => syncServer.row('item', String(itemId)))
      .map((row) => [row?.text, row?.typed]);
  }

  beforeEach(() => {
    syncServer.seed('list', [groceries]);
  });

  it('is each Item taken, one already open there too, and nothing in its Description', async () => {
    syncServer.seed('item', [item('лук', { description: 'красный' }), item('Соль')]);
    const { user } = await start();

    await add(user);

    await waitFor(() => {
      expect(linkedTo(borsch)).toEqual([
        ['лук', true],
        ['Говядина', false],
      ]);
    });
    // In one step: an Item never arrives without its link.
    const pushes = syncServer.pushes.filter(({ operations }) => operations.length > 0);
    expect(pushes).toHaveLength(1);
    expect(syncServer.rows('item').map(({ description }) => description ?? null)).toEqual([
      'красный',
      null,
      null,
    ]);
    const links = syncServer.rows('item_recipe');
    expect(links).toEqual(
      links.map(({ itemId, recipeId }) => itemRecipeRow(String(itemId), String(recipeId))),
    );
  });

  it('is that a bought Item opened again is for this Recipe only', async () => {
    const onion = item('Лук', { done: true });
    syncServer.seed('item', [onion]);
    syncServer.seed('recipe', [plov]);
    syncServer.seed('item_recipe', [itemRecipeRow(onion.id, plov.id)]);
    const { user } = await start();

    await add(user);

    await waitFor(() => {
      expect(linkedTo(borsch)).toEqual([
        ['Лук', false],
        ['Говядина', false],
      ]);
    });
    expect(linkedTo(plov)).toEqual([]);
  });

  it('can be all there is to add, once', async () => {
    syncServer.seed('item', [item('Лук'), item('Говядина')]);
    const { user } = await start();

    await add(user);

    expect(
      await screen.findByText('Все эти продукты уже есть в «Супермаркет»'),
    ).toBeInTheDocument();
    await waitFor(() => {
      expect(linkedTo(borsch)).toHaveLength(2);
    });
    expect(syncServer.operations('item')).toEqual([]);
    await openSheet(user);
    expect(screen.getByRole('button', { name: 'Добавить' })).toBeDisabled();
  });
});

describe('«Обычно есть дома»', () => {
  beforeEach(() => {
    syncServer.seed('list', [groceries]);
  });

  it('learns from adding: unticked goes there, ticked there comes back to «Купить»', async () => {
    const { user } = await start();
    await user.click(await tick('Лук'));
    await showAtHome(user);
    await user.click(await tick('Соль'));
    await add(user);

    expect((await pushedItems(2)).map((fields) => fields?.text)).toEqual(['Говядина', 'Соль']);
    expect(syncServer.row('usually_at_home', atHomeRow('Лук').id)).toEqual(atHomeRow('Лук'));
    expect(syncServer.row('usually_at_home', atHomeRow('Соль').id)).toEqual(
      atHomeRow('Соль', false),
    );
    // Only what changed is sent.
    expect(syncServer.operations('usually_at_home').map(({ fields }) => fields)).toEqual([
      { name: 'лук', atHome: true },
      { atHome: false },
    ]);

    for (const { id: itemId } of syncServer.rows('item')) {
      syncServer.change('item', itemId, 'deleted');
    }
    await announceChanges();
    await openSheet(user);
    await waitFor(() => {
      expect(names('Купить')).toEqual(['✓ Говядина', '✓ Соль']);
    });
    await showAtHome(user);
    expect(names('Обычно есть дома')).toEqual(['Лук']);
  });

  it('learns nothing from a sheet closed without adding', async () => {
    const { user } = await start();
    await user.click(await tick('Лук'));
    await user.click(screen.getByRole('button', { name: 'Отмена' }));

    await openSheet(user);

    expect(names('Купить')).toEqual(['✓ Лук', '✓ Говядина']);
    expect(syncServer.operations('usually_at_home')).toEqual([]);
  });

  it('learns with nothing to add too, and says nothing was added', async () => {
    const { user } = await start();
    await user.click(await tick('Лук'));
    await user.click(await tick('Говядина'));

    await user.click(screen.getByRole('button', { name: 'Готово' }));

    await waitFor(() => {
      expect(screen.queryByRole('dialog')).not.toBeInTheDocument();
    });
    await waitFor(() => {
      expect(syncServer.row('usually_at_home', atHomeRow('Лук').id)).toEqual(atHomeRow('Лук'));
    });
    expect(screen.queryByRole('alert')).not.toBeInTheDocument();
    expect(syncServer.operations('item')).toEqual([]);
    expect(syncServer.operations('item_recipe')).toEqual([]);
    await openSheet(user);
    expect(names('Купить')).toEqual([]);
    // Nothing is changed yet, so there is nothing to remember either.
    expect(screen.getByRole('button', { name: 'Добавить' })).toBeDisabled();
  });

  it('learns with all the rest on the List already, sending only that', async () => {
    const onList = item('Лук');
    syncServer.seed('item', [onList]);
    syncServer.seed('item_recipe', [itemRecipeRow(onList.id, borsch.id)]);
    const { user } = await start();
    expect(screen.getByRole('button', { name: 'Добавить' })).toBeEnabled();
    await user.click(await tick('Говядина'));

    await user.click(screen.getByRole('button', { name: 'Готово' }));

    await waitFor(() => {
      expect(syncServer.pushes.flatMap(({ operations }) => operations)).toMatchObject([
        { table: 'usually_at_home', fields: { name: 'говядина', atHome: true } },
      ]);
    });
    await user.click(await screen.findByRole('button', { name: 'В покупки' }));
    expect(screen.queryByRole('alert')).not.toBeInTheDocument();
  });

  it('shows what the other Member taught it', async () => {
    await start();
    expect(names('Купить')).toEqual(['✓ Лук', '✓ Говядина']);

    syncServer.seed('usually_at_home', [atHomeRow('ЛУК')]);
    await announceChanges();

    await waitFor(() => {
      expect(names('Купить')).toEqual(['✓ Говядина']);
    });
  });

  it('waits for the pull that brings it after the update that adds it', async () => {
    await upgradeStoreFrom(21, async (older) => {
      await older.table('meta').bulkPut([
        { key: 'version', value: 1 },
        { key: 'tables', value: ['recipe', 'list', 'item', 'item_history', 'category'] },
      ]);
      await older.table('recipe').put(borsch);
      await older.table('list').put(groceries);
    });
    const release = syncServer.holdPulls();
    const user = userEvent.setup();
    renderApp(`/recipes/${borsch.id}`);

    await user.click(await screen.findByRole('button', { name: 'В покупки' }));
    const sheet = await screen.findByRole('dialog', { name: 'В покупки' });
    expect(await within(sheet).findByText('Загрузка…')).toBeInTheDocument();
    expect(within(sheet).getByRole('button', { name: 'Добавить' })).toBeDisabled();

    release();
    expect(await tick('Лук')).toBeChecked();
    expect(names('Купить')).toEqual(['✓ Лук', '✓ Говядина']);
  });
});

describe('The Category an Ingredient lands in', () => {
  const vegetables = category('Овощи');
  const meat = category('Мясо');

  beforeEach(() => {
    syncServer.seed('list', [groceries, market]);
    syncServer.seed('category', [vegetables, meat]);
  });

  /** Adds the Recipe's Ingredients to Супермаркет and gives the Category each was sent with. */
  async function categoriesAfterAdding(user: UserEvent) {
    await user.selectOptions(await screen.findByRole('combobox', { name: 'Список' }), groceries.id);
    await add(user);
    await waitFor(() => {
      expect(syncServer.operations('item').some(({ fields }) => fields?.text === 'Говядина')).toBe(
        true,
      );
    });
    return new Map(
      syncServer
        .operations('item')
        .filter(({ fields }) => fields?.listId === groceries.id)
        .map(({ fields }) => [fields?.text, fields?.categoryId]),
    );
  }

  it('is the one the name last had in that List; none for a name never seen there', async () => {
    syncServer.seed('item_history', [
      // Рынок has them elsewhere: another List's memory never counts.
      history('Лук', null, market.id),
      history('ЛУК', vegetables.id),
      history('Говядина', meat.id, market.id),
    ]);
    const { user } = await start();

    expect([...(await categoriesAfterAdding(user))]).toEqual([
      ['Лук', vegetables.id],
      ['Говядина', undefined],
    ]);
  });

  it('is none once the Category is deleted', async () => {
    syncServer.seed('item_history', [history('Лук', vegetables.id), history('Говядина', meat.id)]);
    // Deleted here offline a moment ago, so the history still names it.
    syncServer.change('category', vegetables.id, 'deleted');
    const { user } = await start();

    expect([...(await categoriesAfterAdding(user))]).toEqual([
      ['Лук', undefined],
      ['Говядина', meat.id],
    ]);
  });

  it('follows an Item moved by hand, with no connection too', async () => {
    const onions = item('Лук', { categoryId: vegetables.id });
    syncServer.seed('item', [onions]);
    syncServer.seed('item_history', [history('Лук', vegetables.id)]);
    const user = userEvent.setup();
    const app = renderApp(`/lists/${groceries.id}`);
    await user.click(await screen.findByRole('textbox', { name: 'Товар «Лук»' }));
    syncServer.goOffline();
    await user.click(screen.getByRole('button', { name: 'Категория: Овощи' }));
    await user.click(await screen.findByRole('menuitemradio', { name: 'Мясо' }));
    await user.click(await screen.findByRole('checkbox', { name: 'Куплено «Лук»' }));
    await app.router.navigate(`/recipes/${borsch.id}`);
    await openSheet(user);
    await user.selectOptions(screen.getByRole('combobox', { name: 'Список' }), groceries.id);
    await add(user);
    reconnect();

    await waitFor(() => {
      expect(syncServer.row('item', onions.id)).toMatchObject({ done: false, categoryId: meat.id });
    });
  });

  it.each<[string, (user: UserEvent) => Promise<void>]>([
    [
      'added',
      async (user) => {
        const section = await screen.findByRole('region', { name: 'Мясо' });
        await user.type(
          within(section).getByRole('textbox', { name: 'Новый товар' }),
          'лук{Enter}',
        );
        await screen.findByRole('textbox', { name: 'Товар «лук»' });
      },
    ],
    [
      'renamed',
      async (user) => {
        const text = await screen.findByRole('textbox', { name: 'Товар «Шалот»' });
        await user.clear(text);
        await user.type(text, 'лук{Enter}');
        await screen.findByRole('textbox', { name: 'Товар «лук»' });
      },
    ],
    [
      'opened again',
      async (user) => {
        await user.click(await screen.findByRole('checkbox', { name: 'Куплено «ЛУК»' }));
        await screen.findByRole('textbox', { name: 'Товар «ЛУК»' });
      },
    ],
  ])('follows an Item %s in another Category with no connection', async (how, change) => {
    syncServer.seed('item', [
      item('Шалот', { categoryId: meat.id }),
      ...(how === 'opened again' ? [item('ЛУК', { categoryId: meat.id, done: true })] : []),
    ]);
    syncServer.seed('item_history', [history('Лук', vegetables.id)]);
    const user = userEvent.setup();
    const app = renderApp(`/lists/${groceries.id}`);
    await screen.findByRole('region', { name: 'Мясо' });
    syncServer.goOffline();
    await change(user);
    // Bought again: a Recipe opens it again, in the Category the name has now.
    await user.click(await screen.findByRole('checkbox', { name: /^Куплено «лук»$/i }));
    await app.router.navigate(`/recipes/${borsch.id}`);
    await openSheet(user);
    await user.selectOptions(screen.getByRole('combobox', { name: 'Список' }), groceries.id);
    await add(user);
    reconnect();

    await waitFor(() => {
      expect(
        syncServer
          .rows('item')
          .filter(({ text, done }) => /^лук$/i.test(String(text)) && done !== true)
          .map(({ categoryId }) => categoryId),
      ).toEqual([meat.id]);
    });
  });

  it('is found whatever the case, ё or spaces, as is what is open and usually at home', async () => {
    const recipe = recipeRow('Салат', {
      ingredients: [ingredient('Тёртый сыр'), ingredient('Свёкла'), ingredient('Мёд ')],
    });
    syncServer.seed('recipe', [recipe]);
    syncServer.seed('usually_at_home', [atHomeRow('мед')]);
    syncServer.seed('item', [item(' СВЕКЛА')]);
    syncServer.seed('item_history', [history('ТЕРТЫЙ СЫР', vegetables.id)]);
    const { user } = await start(recipe);
    await user.selectOptions(screen.getByRole('combobox', { name: 'Список' }), groceries.id);

    expect(names('Купить')).toEqual(['✓ Тёртый сыр']);
    await showAtHome(user);
    expect(names('Обычно есть дома')).toEqual(['Мёд']);
    await add(user);
    expect(await pushedItems(1)).toEqual([
      { listId: groceries.id, text: 'Тёртый сыр', categoryId: vegetables.id, typed: false },
    ]);
  });

  it('is not for a name typed by hand', async () => {
    syncServer.seed('item_history', [history('Лук', vegetables.id)]);
    const user = userEvent.setup();
    renderApp(`/lists/${groceries.id}`);
    const unnamed = await screen.findByRole('region', { name: 'Без категории' });

    await user.type(within(unnamed).getByRole('textbox', { name: 'Новый товар' }), 'Лук{Enter}');

    expect(await pushedItems(1)).toEqual([{ listId: groceries.id, text: 'Лук' }]);
  });
});

describe('With no connection', () => {
  it('all of it works, also after a restart, and arrives once it is back', async () => {
    const vegetables = category('Овощи');
    syncServer.seed('list', [groceries]);
    syncServer.seed('category', [vegetables]);
    syncServer.seed('item_history', [history('лук', vegetables.id)]);
    const first = await start();
    await first.user.click(screen.getByRole('button', { name: 'Отмена' }));
    first.app.unmount();

    const user = userEvent.setup();
    const offline = renderApp(`/recipes/${borsch.id}`, { offline: true });
    await openSheet(user);
    await user.click(await tick('Говядина'));
    await add(user);
    expect(await screen.findByText('Добавлено в «Супермаркет»: 1 продукт')).toBeInTheDocument();
    offline.unmount();

    renderApp(`/recipes/${borsch.id}`, { offline: true });
    const sheet = await openSheet(user);
    expect(within(sheet).getByText('уже в списке')).toBeInTheDocument();
    await showAtHome(user);
    expect(names('Обычно есть дома')).toEqual(['Говядина', 'Соль']);
    expect(syncServer.operations('item')).toEqual([]);

    reconnect();
    expect(await pushedItems(1)).toEqual([
      { listId: groceries.id, text: 'Лук', categoryId: vegetables.id, typed: false },
    ]);
    expect(syncServer.row('usually_at_home', atHomeRow('Говядина').id)).toEqual(
      atHomeRow('Говядина'),
    );
  });
});
