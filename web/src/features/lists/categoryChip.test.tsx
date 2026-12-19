import { screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { beforeEach, describe, expect, it } from 'vitest';
import { anna, categoryRow, itemRow, listRow, sessionHandler } from '@/test/fixtures';
import { renderApp } from '@/test/renderApp';
import { server } from '@/test/server';
import { reconnect, syncServer } from '@/test/syncServer';

// The Category chip (spec #4, ticket #73): under a shopping Item being edited, when the List has
// named Categories, a menu that moves the Item to another Category.

const groceries = listRow(1, 'Супермаркет', 'SHOPPING', { unnamedCategoryPosition: 2 });

const food = categoryRow(1, groceries.id, 'Еда', 1);
const chemicals = categoryRow(2, groceries.id, 'Бытовая химия', 3);

/** The `n`th open Item, in this Category. */
function item(n: number, text: string, categoryId: string | null, listId = groceries.id) {
  return itemRow(n, listId, text, { categoryId });
}

/** The open Items' texts in the section named `name`, top to bottom. */
async function itemTexts(name: string) {
  const rows = within(await screen.findByRole('region', { name })).queryAllByRole('listitem');
  return rows.map((row) => within(row).queryByRole('textbox')?.getAttribute('value') ?? '');
}

beforeEach(() => {
  document.cookie = 'XSRF-TOKEN=token-from-server';
  server.use(sessionHandler({ bootstrapRequired: false, member: anna }).handler);
});

describe('The Category chip', () => {
  it('shows the Item’s Category under it while it is edited', async () => {
    syncServer.seed('list', [groceries]);
    syncServer.seed('category', [food, chemicals]);
    syncServer.seed('item', [item(1, 'Молоко', food.id)]);
    const user = userEvent.setup();

    renderApp(`/lists/${groceries.id}`);
    const text = await screen.findByRole('textbox', { name: 'Товар «Молоко»' });
    expect(screen.queryByRole('button', { name: /^Категория:/ })).not.toBeInTheDocument();

    await user.click(text);

    expect(screen.getByRole('button', { name: 'Категория: Еда' })).toHaveTextContent('Еда');
  });

  it('lists the Categories in order, «Без категории» in its place, the current one ticked', async () => {
    syncServer.seed('list', [groceries]);
    syncServer.seed('category', [chemicals, food]);
    syncServer.seed('item', [item(1, 'Хлеб', null)]);
    const user = userEvent.setup();

    renderApp(`/lists/${groceries.id}`);
    await user.click(await screen.findByRole('textbox', { name: 'Товар «Хлеб»' }));
    await user.click(screen.getByRole('button', { name: 'Категория: Без категории' }));

    const choices = within(await screen.findByRole('menu')).getAllByRole('menuitemradio');
    expect(choices.map((choice) => choice.textContent)).toEqual([
      'Еда',
      'Без категории',
      'Бытовая химия',
    ]);
    expect(choices.map((choice) => choice.getAttribute('aria-checked'))).toEqual([
      'false',
      'true',
      'false',
    ]);
  });

  it('moves the Item to the picked Category at once, sending only `categoryId`, offline too', async () => {
    syncServer.seed('list', [groceries]);
    syncServer.seed('category', [food, chemicals]);
    syncServer.seed('item', [item(1, 'Молоко', null), item(2, 'Сыр', food.id)]);
    const user = userEvent.setup();

    renderApp(`/lists/${groceries.id}`);
    await user.click(await screen.findByRole('textbox', { name: 'Товар «Молоко»' }));
    syncServer.goOffline();
    await user.click(screen.getByRole('button', { name: 'Категория: Без категории' }));
    await user.click(await screen.findByRole('menuitemradio', { name: 'Еда' }));

    await waitFor(async () => {
      expect(await itemTexts('Еда')).toEqual(['Молоко', 'Сыр']);
    });
    expect(await itemTexts('Без категории')).toEqual([]);
    expect(syncServer.pushes).toEqual([]);

    reconnect();

    await waitFor(() => {
      expect(syncServer.operations('item')).toEqual([
        expect.objectContaining({ op: 'upsert', fields: { categoryId: food.id } }),
      ]);
    });
  });

  it('moves the Item to «Без категории» by sending a null `categoryId`', async () => {
    syncServer.seed('list', [groceries]);
    syncServer.seed('category', [food, chemicals]);
    syncServer.seed('item', [item(1, 'Мыло', chemicals.id)]);
    const user = userEvent.setup();

    renderApp(`/lists/${groceries.id}`);
    await user.click(await screen.findByRole('textbox', { name: 'Товар «Мыло»' }));
    await user.click(screen.getByRole('button', { name: 'Категория: Бытовая химия' }));
    await user.click(await screen.findByRole('menuitemradio', { name: 'Без категории' }));

    await waitFor(async () => {
      expect(await itemTexts('Без категории')).toEqual(['Мыло']);
    });
    expect(await itemTexts('Бытовая химия')).toEqual([]);
    await waitFor(() => {
      expect(syncServer.operations('item').map((op) => op.fields)).toEqual([{ categoryId: null }]);
    });
  });

  it('is not shown on a Shopping list without named Categories', async () => {
    const pharmacy = listRow(3, 'Аптека', 'SHOPPING');
    syncServer.seed('list', [pharmacy]);
    syncServer.seed('item', [item(1, 'Аспирин', null, pharmacy.id)]);
    const user = userEvent.setup();

    renderApp(`/lists/${pharmacy.id}`);
    await user.click(await screen.findByRole('textbox', { name: 'Товар «Аспирин»' }));

    expect(screen.getByRole('textbox', { name: 'Описание «Аспирин»' })).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: /^Категория:/ })).not.toBeInTheDocument();
  });

  it.each([
    ['TODO', 'Задача «Позвонить»'],
    ['WISH', 'Желание «Позвонить»'],
  ] as const)('is not shown on a %s item', async (kind, field) => {
    const other = listRow(4, 'Другое', kind);
    syncServer.seed('list', [other]);
    syncServer.seed('category', [categoryRow(5, other.id, 'Дом', 1)]);
    syncServer.seed('item', [item(1, 'Позвонить', null, other.id)]);
    const user = userEvent.setup();

    renderApp(`/lists/${other.id}`);
    await user.click(await screen.findByRole('textbox', { name: field }));

    expect(screen.getByRole('textbox', { name: 'Описание «Позвонить»' })).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: /^Категория:/ })).not.toBeInTheDocument();
  });
});
