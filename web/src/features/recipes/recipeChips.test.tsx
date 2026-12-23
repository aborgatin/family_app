import { screen, waitFor, within } from '@testing-library/react';
import userEvent, { type UserEvent } from '@testing-library/user-event';
import { beforeEach, describe, expect, it } from 'vitest';
import { anna, itemRow, listRow, moduleChoiceRow, sessionHandler } from '@/test/fixtures';
import { upgradeStoreFrom } from '@/test/olderStore';
import { ingredient, itemRecipeRow, recipeRow } from '@/test/recipes';
import { renderApp } from '@/test/renderApp';
import { server } from '@/test/server';
import { announceChanges, reconnect, syncServer } from '@/test/syncServer';

// «Из рецептов» above a Shopping list (spec #218, ticket #256): a chip per Recipe with an open Item
// there, × that takes back what is there only for it, and «Отменить».

const groceries = listRow(1, 'Супермаркет', 'SHOPPING');
const market = listRow(2, 'Рынок', 'SHOPPING');
const borsch = recipeRow('Борщ', { ingredients: [ingredient('Лук'), ingredient('Говядина')] });
const plov = recipeRow('Плов', { ingredients: [ingredient('Лук'), ingredient('Рис')] });

let rows = 0;

/** An Item of Супермаркет, there only for these Recipes unless `fields` say it is typed. */
function itemFor(
  text: string,
  recipes: readonly { id: string }[],
  fields: Record<string, unknown> = {},
) {
  rows += 1;
  const item = itemRow(rows, groceries.id, text, { typed: false, ...fields });
  syncServer.seed('item', [item]);
  for (const { id } of recipes) syncServer.seed('item_recipe', [itemRecipeRow(item.id, id)]);
  return item;
}

beforeEach(() => {
  localStorage.clear();
  document.cookie = 'XSRF-TOKEN=token-from-server';
  server.use(sessionHandler({ bootstrapRequired: false, member: anna }).handler);
  syncServer.seed('module_choice', [moduleChoiceRow('recipes', { shown: true })]);
  syncServer.seed('list', [groceries, market]);
  syncServer.seed('recipe', [plov, borsch]);
});

async function openList(list = groceries, options: { offline?: boolean } = {}) {
  const app = renderApp(`/lists/${list.id}`, options);
  await screen.findByRole('heading', { level: 1, name: list.name });
  await screen.findAllByRole('textbox', { name: 'Новый товар' });
  return { app, user: userEvent.setup() };
}

/** The Recipes with a chip, left to right. */
function chips() {
  const group = screen.queryByRole('region', { name: 'Из рецептов' });
  return group === null
    ? []
    : within(group)
        .getAllByRole('listitem')
        .map((chip) => chip.textContent);
}

async function shows(...recipes: string[]) {
  await waitFor(() => {
    expect(chips()).toEqual(recipes);
  });
}

function takeBack(user: UserEvent, recipe: string) {
  return user.click(
    screen.getByRole('button', { name: `Убрать из списка продукты рецепта «${recipe}»` }),
  );
}

/** The open Items on the screen, then the bought ones, each as «Лук» or «✓ Лук». */
function items() {
  return screen
    .queryAllByRole('checkbox', { name: /^Куплено «/ })
    .map(
      (box) =>
        (box.getAttribute('aria-checked') === 'true' ? '✓ ' : '') +
        (/«(.*)»/.exec(box.getAttribute('aria-label') ?? '')?.[1] ?? '?'),
    );
}

/** Waits for the open Items, then the bought ones: they are read apart from the chips. */
async function itemsAre(...texts: string[]) {
  await waitFor(() => {
    expect(items()).toEqual(texts);
  });
}

/**
 * Waits until the screen shows a later change of the server, so everything before it has had its
 * time to show: then what isn't there won't come.
 */
async function settled() {
  itemFor('Последний', [], { typed: true });
  await announceChanges();
  await screen.findByRole('textbox', { name: 'Товар «Последний»' });
}

/** Waits until the server's Items and links are exactly what this device shows. */
async function serverHas(...texts: string[]) {
  await waitFor(() => {
    expect(
      syncServer
        .rows('item')
        .map(({ text, done }) => `${done === true ? '✓ ' : ''}${String(text)}`)
        .sort(),
    ).toEqual([...texts].sort());
  });
  await waitFor(() => {
    expect(items().sort()).toEqual([...texts].sort());
  });
}

/** × has arrived and been answered: only then is an Item that is back the server's. */
async function takenBackOnServer(...left: string[]) {
  await shows(...left);
  await waitFor(() => {
    expect(syncServer.operations('item_recipe').map(({ op }) => op)).toEqual(['delete']);
  });
}

describe('The chips «Из рецептов»', () => {
  it('are one per Recipe with an open Item on this List, by name', async () => {
    itemFor('Лук', [plov, borsch]);
    itemFor('Говядина', [borsch]);
    itemFor('Рис', [plov], { done: true });
    await openList();

    await shows('Борщ', 'Плов');
  });

  it('are not there for what is only bought, on another List, or typed', async () => {
    itemFor('Лук', [borsch], { done: true });
    itemFor('Рис', [plov], { listId: market.id });
    itemFor('Соль', [], { typed: true });
    await openList();

    expect(await screen.findByRole('textbox', { name: 'Товар «Соль»' })).toBeInTheDocument();
    await settled();
    expect(chips()).toEqual([]);
  });

  it('go with the last open Item, bought or deleted', async () => {
    const onion = itemFor('Лук', [borsch]);
    itemFor('Говядина', [borsch]);
    itemFor('Рис', [plov]);
    const { user } = await openList();
    await shows('Борщ', 'Плов');

    await user.click(screen.getByRole('checkbox', { name: 'Куплено «Рис»' }));
    await shows('Борщ');
    await user.click(screen.getByRole('checkbox', { name: 'Куплено «Говядина»' }));
    await shows('Борщ');
    syncServer.change('item', onion.id, 'deleted');
    await announceChanges();
    await shows();
  });

  it('go with a deleted Recipe, whose Items stay', async () => {
    itemFor('Лук', [borsch]);
    await openList();
    await shows('Борщ');

    syncServer.change('recipe', borsch.id, 'deleted');
    await announceChanges();

    await shows();
    await itemsAre('Лук');
  });

  it('are not shown to a Member with the Module off; the Items are, and turning it on shows them', async () => {
    syncServer.seed('module_choice', [moduleChoiceRow('recipes', { shown: false })]);
    itemFor('Лук', [borsch]);
    await openList();
    expect(await screen.findByRole('textbox', { name: 'Товар «Лук»' })).toBeInTheDocument();
    await settled();
    expect(chips()).toEqual([]);

    syncServer.change('module_choice', moduleChoiceRow('recipes', {}).id, { shown: true });
    await announceChanges();

    await shows('Борщ');
  });

  it('are not shown to a Member who never turned the Module on', async () => {
    syncServer.change('module_choice', moduleChoiceRow('recipes', {}).id, 'deleted');
    itemFor('Лук', [borsch]);
    await openList();

    expect(await screen.findByRole('textbox', { name: 'Товар «Лук»' })).toBeInTheDocument();
    await settled();
    expect(chips()).toEqual([]);
  });
});

describe('× on a chip', () => {
  it('takes back the open Items there only for the Recipe, and leaves every other', async () => {
    itemFor('Говядина', [borsch]);
    itemFor('Красный лук', [borsch]);
    itemFor('Морковь', [borsch, plov]);
    itemFor('Соль', [borsch], { typed: true });
    itemFor('Свёкла', [borsch], { done: true });
    const { user } = await openList();
    await shows('Борщ', 'Плов');

    await takeBack(user, 'Борщ');

    await shows('Плов');
    await itemsAre('Морковь', 'Соль', '✓ Свёкла');
    expect(await screen.findByText('Убрано из списка: 2 продукта')).toBeInTheDocument();
    await serverHas('Морковь', 'Соль', '✓ Свёкла');
    // The device says only that the Recipe is taken back: the server decides about the Items.
    expect(syncServer.operations('item')).toEqual([]);
  });

  it('says so when every Item stays', async () => {
    itemFor('Соль', [borsch], { typed: true });
    const { user } = await openList();
    await shows('Борщ');

    await takeBack(user, 'Борщ');

    await shows();
    expect(
      await screen.findByText('Рецепт «Борщ» убран, его продукты остались в списке'),
    ).toBeInTheDocument();
    await serverHas('Соль');
  });

  it('of the last Recipe takes back an Item two needed', async () => {
    itemFor('Лук', [borsch, plov]);
    const { user } = await openList();
    await shows('Борщ', 'Плов');

    await takeBack(user, 'Борщ');
    await shows('Плов');
    await takeBack(user, 'Плов');

    await shows();
    await serverHas();
  });

  it('takes back an Item only a deleted Recipe needed too, with no connection too', async () => {
    itemFor('Лук', [borsch, plov]);
    const { user } = await openList();
    await shows('Борщ', 'Плов');
    syncServer.change('recipe', plov.id, 'deleted');
    await announceChanges();
    await shows('Борщ');
    await itemsAre('Лук');
    syncServer.goOffline();

    await takeBack(user, 'Борщ');

    await shows();
    await itemsAre();
    expect(await screen.findByText('Убрано из списка: 1 продукт')).toBeInTheDocument();
    reconnect();
    await serverHas();
  });

  it('takes back an Item whose other Recipe was deleted before this device heard', async () => {
    itemFor('Лук', [borsch, plov]);
    const { user } = await openList();
    await shows('Борщ', 'Плов');
    syncServer.change('recipe', plov.id, 'deleted');

    await takeBack(user, 'Борщ');

    await serverHas();
  });

  it('leaves an Item another Recipe needs, also once that one is deleted', async () => {
    itemFor('Лук', [borsch, plov]);
    const { user } = await openList();
    await shows('Борщ', 'Плов');
    await takeBack(user, 'Борщ');
    await takenBackOnServer('Плов');

    syncServer.change('recipe', plov.id, 'deleted');
    await announceChanges();

    await shows();
    await serverHas('Лук');
  });

  it('takes back an Item renamed since', async () => {
    itemFor('Лук', [borsch]);
    const { user } = await openList();
    const text = await screen.findByRole('textbox', { name: 'Товар «Лук»' });
    await user.clear(text);
    await user.type(text, 'Шалот{Enter}');
    await shows('Борщ');

    await takeBack(user, 'Борщ');

    await serverHas();
  });

  it('leaves an Item whose name a Member typed while it was open', async () => {
    itemFor('Лук', [borsch]);
    const { user } = await openList();
    await shows('Борщ');
    await user.type(screen.getByRole('textbox', { name: 'Новый товар' }), 'лук{Enter}');
    await waitFor(() => {
      expect(syncServer.operations('item').map(({ fields }) => fields)).toEqual([{ typed: true }]);
    });

    await takeBack(user, 'Борщ');

    await shows();
    await serverHas('Лук');
  });

  it('takes back an Item ticked by mistake, once the tick is taken off', async () => {
    itemFor('Лук', [borsch]);
    const { user } = await openList();
    await shows('Борщ');
    await user.click(screen.getByRole('checkbox', { name: 'Куплено «Лук»' }));
    await shows();
    await serverHas('✓ Лук');
    await user.click(screen.getByRole('checkbox', { name: 'Куплено «Лук»' }));
    await shows('Борщ');
    await serverHas('Лук');

    await takeBack(user, 'Борщ');

    await shows();
    await serverHas();
  });

  it('leaves a bought Item typed again, which is no Recipe’s any more', async () => {
    itemFor('Лук', [borsch, plov], { done: true });
    itemFor('Говядина', [borsch]);
    const { user } = await openList();
    await shows('Борщ');
    syncServer.goOffline();
    await user.type(screen.getByRole('textbox', { name: 'Новый товар' }), 'лук{Enter}');
    await itemsAre('Лук', 'Говядина');
    expect(chips()).toEqual(['Борщ']);

    await takeBack(user, 'Борщ');

    await shows();
    await itemsAre('Лук');
    reconnect();
    await serverHas('Лук');
  });

  it('puts back an Item the server knows another reason for', async () => {
    const onion = itemFor('Лук', [borsch]);
    const { user } = await openList();
    await shows('Борщ');
    // The other Member typed it a moment ago: this device hasn't heard.
    syncServer.change('item', onion.id, { typed: true });

    await takeBack(user, 'Борщ');
    await takenBackOnServer();

    await serverHas('Лук');
    expect(chips()).toEqual([]);
  });
});

describe('«Отменить»', () => {
  const undo = async (user: UserEvent) => {
    await user.click(await screen.findByRole('button', { name: 'Отменить' }));
  };

  it('brings back the Items and the chip as they were', async () => {
    itemFor('Говядина', [borsch], { description: 'на косточке' });
    itemFor('Морковь', [borsch, plov]);
    itemFor('Соль', [borsch], { typed: true });
    itemFor('Свёкла', [borsch], { done: true });
    const before = { items: syncServer.rows('item'), links: syncServer.rows('item_recipe') };
    const { user } = await openList();
    await shows('Борщ', 'Плов');
    const shown = items();
    await takeBack(user, 'Борщ');
    await serverHas('Морковь', 'Соль', '✓ Свёкла');

    await undo(user);

    await shows('Борщ', 'Плов');
    await itemsAre(...shown);
    expect(screen.queryByText(/^Убрано из списка/)).not.toBeInTheDocument();
    await waitFor(() => {
      expect(syncServer.rows('item_recipe')).toEqual(expect.arrayContaining(before.links));
    });
    expect(syncServer.rows('item')).toEqual(before.items);

    await takeBack(user, 'Борщ');
    await serverHas('Морковь', 'Соль', '✓ Свёкла');
  });

  it('brings back an Item only a deleted Recipe needed too', async () => {
    itemFor('Лук', [borsch, plov]);
    syncServer.change('recipe', plov.id, 'deleted');
    const { user } = await openList();
    await shows('Борщ');
    await takeBack(user, 'Борщ');
    await serverHas();

    await undo(user);

    await shows('Борщ');
    await serverHas('Лук');
    await takeBack(user, 'Борщ');
    await serverHas();
  });

  it('goes with the message', async () => {
    itemFor('Лук', [borsch]);
    const { user } = await openList();
    await shows('Борщ');
    await takeBack(user, 'Борщ');

    await user.click(await screen.findByRole('button', { name: 'Закрыть' }));

    expect(screen.queryByRole('button', { name: 'Отменить' })).not.toBeInTheDocument();
    await serverHas();
  });

  it('leaves an Item that came back meanwhile, for another reason, as it is', async () => {
    const onion = itemFor('Лук', [borsch]);
    const { user } = await openList();
    await shows('Борщ');
    syncServer.change('item', onion.id, { typed: true });
    await takeBack(user, 'Борщ');
    await takenBackOnServer();
    await serverHas('Лук');
    syncServer.goOffline();

    await undo(user);
    await shows('Борщ');
    await takeBack(user, 'Борщ');

    await shows();
    await itemsAre('Лук');
  });

  it('leaves an Item bought meanwhile bought', async () => {
    const onion = itemFor('Лук', [borsch]);
    const { user } = await openList();
    await shows('Борщ');
    // The other Member bought it a moment ago: this device hasn't heard.
    syncServer.change('item', onion.id, { done: true });
    await takeBack(user, 'Борщ');
    await takenBackOnServer();
    await serverHas('✓ Лук');
    syncServer.goOffline();

    await undo(user);

    await waitFor(() => {
      expect(screen.queryByRole('button', { name: 'Отменить' })).not.toBeInTheDocument();
    });
    await itemsAre('✓ Лук');
    reconnect();
    await waitFor(() => {
      expect(syncServer.operations('item_recipe')).toHaveLength(2);
    });
    await serverHas('✓ Лук');
  });

  it('is about the last ×', async () => {
    itemFor('Говядина', [borsch]);
    itemFor('Рис', [plov]);
    const { user } = await openList();
    await shows('Борщ', 'Плов');
    await takeBack(user, 'Борщ');
    await shows('Плов');
    await takeBack(user, 'Плов');
    await shows();
    // The message may still be the first ×'s for a moment: it is replaced at once.
    await waitFor(() => {
      expect(screen.getAllByRole('alert')).toHaveLength(1);
    });

    await undo(user);

    await shows('Плов');
    await serverHas('Рис');
  });

  it('gives the Recipe the Item typed again meanwhile, not a second one of the name', async () => {
    itemFor('Лук', [borsch]);
    itemFor('Говядина', [borsch]);
    const { user } = await openList();
    await shows('Борщ');
    await takeBack(user, 'Борщ');
    await shows();
    await user.type(screen.getByRole('textbox', { name: 'Новый товар' }), 'лук{Enter}');
    await serverHas('лук');

    await undo(user);

    await shows('Борщ');
    await serverHas('Говядина', 'лук');
    await takeBack(user, 'Борщ');
    await serverHas('лук');
  });

  it('brings back an Item with a Description beside one typed again meanwhile', async () => {
    itemFor('Лук', [borsch], { description: 'красный' });
    const { user } = await openList();
    await shows('Борщ');
    await takeBack(user, 'Борщ');
    await shows();
    await user.type(screen.getByRole('textbox', { name: 'Новый товар' }), 'лук{Enter}');
    await serverHas('лук');

    await undo(user);

    await serverHas('Лук', 'лук');
  });

  it('leaves an Item the other Member deleted meanwhile deleted', async () => {
    const onion = itemFor('Лук', [borsch]);
    itemFor('Говядина', [borsch]);
    const { user } = await openList();
    await shows('Борщ');
    syncServer.goOffline();
    await takeBack(user, 'Борщ');
    syncServer.change('item', onion.id, 'deleted');

    await undo(user);
    await shows('Борщ');
    reconnect();

    await serverHas('Говядина');
    await shows('Борщ');
  });
});

describe('With no connection', () => {
  it('the chips and × work after a restart, and arrive once it is back', async () => {
    itemFor('Лук', [borsch]);
    itemFor('Соль', [borsch], { typed: true });
    itemFor('Рис', [plov]);
    const first = await openList();
    await shows('Борщ', 'Плов');
    first.app.unmount();

    const second = await openList(groceries, { offline: true });
    await shows('Борщ', 'Плов');
    await takeBack(second.user, 'Борщ');
    await shows('Плов');
    second.app.unmount();
    await openList(groceries, { offline: true });
    await shows('Плов');
    await itemsAre('Соль', 'Рис');
    expect(syncServer.pushes).toEqual([]);

    reconnect();
    await serverHas('Соль', 'Рис');
    await shows('Плов');
  });

  it('× and «Отменить» leave everything as it was once it is back', async () => {
    itemFor('Лук', [borsch]);
    const before = syncServer.rows('item');
    const { user } = await openList();
    await shows('Борщ');
    syncServer.goOffline();
    await takeBack(user, 'Борщ');
    await shows();
    await user.click(await screen.findByRole('button', { name: 'Отменить' }));
    await shows('Борщ');

    reconnect();

    await waitFor(() => {
      expect(syncServer.operations('item_recipe')).toHaveLength(2);
    });
    await serverHas('Лук');
    expect(syncServer.rows('item')).toEqual(before);
    await shows('Борщ');
  });
});

describe('The local store', () => {
  it('upgrades a version 20 store: what waited is sent, and its Items are nobody’s but the Members’', async () => {
    const milk = itemRow(901, groceries.id, 'Молоко');
    const bread = itemRow(902, groceries.id, 'Хлеб', { done: true });
    syncServer.seed('item', [milk, bread]);
    const onion = itemFor('Лук', [borsch]);
    const added = '01900000-0000-7000-8000-000000000903';
    await upgradeStoreFrom(20, async (older) => {
      await older.table('meta').bulkPut([
        { key: 'owner', value: anna.id },
        { key: 'ownerCopy', value: anna },
        { key: 'version', value: syncServer.latestVersion },
        { key: 'tables', value: ['list', 'item', 'category', 'item_history', 'module_choice'] },
      ]);
      await older.table('list').put(groceries);
      await older.table('item').bulkPut([
        // As the app before Recipes kept and sent them: with no `typed`.
        { ...milk, typed: undefined, text: 'Молоко 2 л' },
        { ...bread, typed: undefined, done: false },
        { id: added, listId: groceries.id, text: 'Рис', done: false },
      ]);
      await older.table('outbox').bulkAdd([
        { table: 'item', id: milk.id, op: 'upsert', fields: { text: 'Молоко 2 л' } },
        { table: 'item', id: bread.id, op: 'upsert', fields: { done: false } },
        {
          table: 'item',
          id: added,
          op: 'upsert',
          fields: { listId: groceries.id, text: 'Рис', done: false },
          creates: true,
        },
      ]);
    });

    // Offline, the update shows what was there, with no chips yet.
    const first = await openList(groceries, { offline: true });
    await itemsAre('Молоко 2 л', 'Хлеб', 'Рис');
    expect(chips()).toEqual([]);

    reconnect();
    await shows('Борщ');
    await serverHas('Молоко 2 л', 'Хлеб', 'Рис', 'Лук');
    expect(syncServer.operations('item').map(({ id }) => id)).toEqual([milk.id, bread.id, added]);
    await waitFor(() => {
      expect(syncServer.row('item', added)).toMatchObject({ typed: true });
    });

    syncServer.seed(
      'item_recipe',
      [milk.id, bread.id, added].map((id) => itemRecipeRow(id, borsch.id)),
    );
    await announceChanges();
    await takeBack(first.user, 'Борщ');
    await serverHas('Молоко 2 л', 'Хлеб', 'Рис');
    expect(syncServer.row('item', onion.id)).toBeUndefined();
  });
});
