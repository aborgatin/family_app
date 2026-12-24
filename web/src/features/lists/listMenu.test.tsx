import { screen, waitFor, within } from '@testing-library/react';
import userEvent, { type UserEvent } from '@testing-library/user-event';
import { beforeEach, describe, expect, it } from 'vitest';
import { anna, boris, childListRow, listRow, masha, pinRow, sessionHandler } from '@/test/fixtures';
import { goalListRow, goalRow, goalsProfileRow } from '@/test/goals';
import { navBarButton, openMoreMenu, pickFromMoreMenu } from '@/test/navBar';
import { renderApp } from '@/test/renderApp';
import { server } from '@/test/server';
import { reconnect, syncServer } from '@/test/syncServer';

// The List menu (spec #285, ticket #286): what the List screen's «⋯» holds and for whom, and
// «Удалить», which asks first. Where the app goes after deleting is in listsScreen.test.tsx.
// Anna is the Member on this device.

const groceries = listRow(1, 'Продукты', 'SHOPPING');
const own = listRow(2, 'Ремонт', 'TODO', { visibility: 'PRIVATE' });
const school = childListRow(3, 'Школа', 'TODO');

beforeEach(() => {
  document.cookie = 'XSRF-TOKEN=token-from-server';
  server.use(sessionHandler({ bootstrapRequired: false, member: anna }).handler);
  syncServer.seed('child', [masha]);
});

/** Opens «⋯» once the Pins are read (with the Pin entry), and gives its entries top to bottom. */
async function menuEntries(user: UserEvent) {
  await openMoreMenu(user);
  await screen.findByRole('menuitem', { name: /главной/ });
  return screen.getAllByRole('menuitem').map((entry) => entry.textContent);
}

describe('The List menu', () => {
  it.each([
    ['a List', groceries],
    ['a Child list', school],
  ])('holds «Настройки», the Pin entry and «Удалить» for the Owner of %s', async (_, list) => {
    syncServer.seed('list', [list]);
    const user = userEvent.setup();

    renderApp(`/lists/${list.id}`);
    await screen.findByRole('heading', { level: 1, name: list.name });

    expect(await menuEntries(user)).toEqual(['Настройки', 'Закрепить на главной', 'Удалить']);
  });

  it('offers «Открепить от главной» in the same place on a pinned List', async () => {
    syncServer.seed('list', [groceries]);
    syncServer.seed('pin', [pinRow(1, groceries.id)]);
    const user = userEvent.setup();

    renderApp(`/lists/${groceries.id}`);
    await screen.findByRole('heading', { level: 1, name: 'Продукты' });

    expect(await menuEntries(user)).toEqual(['Настройки', 'Открепить от главной', 'Удалить']);
  });

  it.each([
    ['a List', groceries],
    ['a Child list', school],
  ])('has no «Удалить» for a Member who is not the Owner of %s', async (_, list) => {
    syncServer.seed('list', [{ ...list, ownerId: boris.id }]);
    const user = userEvent.setup();

    renderApp(`/lists/${list.id}`);
    await screen.findByRole('heading', { level: 1, name: list.name });

    expect(await menuEntries(user)).toEqual(['Настройки', 'Закрепить на главной']);
  });

  it('holds only the Pin entry for a Goal list, whose Goal page stands for its screen', async () => {
    const marathon = goalRow(1, 'Марафон', 2026);
    syncServer.seed('goals_profile', [goalsProfileRow(true)]);
    syncServer.seed('goal', [marathon]);
    syncServer.seed('list', [goalListRow(1, marathon)]);
    const user = userEvent.setup();

    renderApp(`/goals/${marathon.id}`);
    await screen.findByRole('heading', { level: 1, name: 'Марафон' });

    expect(await menuEntries(user)).toEqual(['Закрепить на главной']);
  });
});

describe('«Удалить» in the List menu', () => {
  it.each([
    ['a Private List', own, 'Удалить „Ремонт“ со всем содержимым?'],
    [
      'a Shared List',
      groceries,
      'Удалить „Продукты“ со всем содержимым? Список пропадёт у вас обоих.',
    ],
  ])('asks about %s and deletes nothing before «Удалить»', async (_, list, question) => {
    syncServer.seed('list', [list]);
    const user = userEvent.setup();

    const app = renderApp(`/lists/${list.id}`);
    await screen.findByRole('heading', { level: 1, name: list.name });
    await pickFromMoreMenu(user, 'Удалить');

    const sheet = await screen.findByRole('dialog', { name: question });
    expect(
      within(sheet)
        .getAllByRole('button')
        .map((button) => button.textContent),
    ).toEqual(['Удалить', 'Отменить']);
    await user.click(within(sheet).getByRole('button', { name: 'Отменить' }));

    await waitFor(() => {
      expect(screen.queryByRole('dialog')).not.toBeInTheDocument();
    });
    expect(app.location()).toBe(`/lists/${list.id}`);
    expect(screen.getByRole('heading', { level: 1, name: list.name })).toBeInTheDocument();
    expect(syncServer.operations('list')).toEqual([]);
  });

  it.each([
    [
      '«Отменить»',
      (user: UserEvent) => user.click(screen.getByRole('button', { name: 'Отменить' })),
    ],
    ['Esc', (user: UserEvent) => user.keyboard('{Escape}')],
  ])('puts the focus back on «⋯» after %s', async (_, cancel) => {
    syncServer.seed('list', [groceries]);
    const user = userEvent.setup();

    renderApp(`/lists/${groceries.id}`);
    await screen.findByRole('heading', { level: 1, name: 'Продукты' });
    await pickFromMoreMenu(user, 'Удалить');
    await screen.findByRole('dialog');
    await cancel(user);

    await waitFor(() => {
      expect(navBarButton('Ещё')).toHaveFocus();
    });
  });

  it('deletes with no connection too, and sends it once the server is back', async () => {
    syncServer.seed('list', [groceries, own]);
    const user = userEvent.setup();

    const app = renderApp(`/lists/${groceries.id}`);
    await screen.findByRole('heading', { level: 1, name: 'Продукты' });
    syncServer.goOffline();
    await pickFromMoreMenu(user, 'Удалить');
    await user.click(
      within(await screen.findByRole('dialog')).getByRole('button', { name: 'Удалить' }),
    );

    await waitFor(() => {
      expect(app.location()).toBe('/lists');
    });
    expect(await screen.findByText('Списков пока нет')).toBeInTheDocument();
    await user.click(await screen.findByRole('button', { name: 'Закрыть' }));
    expect(syncServer.operations('list')).toEqual([]);

    syncServer.goOnline();
    reconnect();
    await waitFor(() => {
      expect(syncServer.operations('list')).toEqual([
        { table: 'list', id: groceries.id, op: 'delete' },
      ]);
    });
  });
});
