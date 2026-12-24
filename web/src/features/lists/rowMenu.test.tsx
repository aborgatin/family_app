import { act, createEvent, fireEvent, screen, waitFor, within } from '@testing-library/react';
import userEvent, { type UserEvent } from '@testing-library/user-event';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import {
  anna,
  boris,
  categoryRow,
  childListRow,
  listRow,
  masha,
  pinRow,
  sessionHandler,
} from '@/test/fixtures';
import { goalListRow, goalRow, goalsProfileRow } from '@/test/goals';
import { backLink } from '@/test/navBar';
import { renderApp } from '@/test/renderApp';
import { server } from '@/test/server';
import { reconnect, syncServer } from '@/test/syncServer';

// The List menu on a List's row (spec #285, ticket #288): a long press on touch, a right-click or
// the keyboard opens what the List screen's «⋯» holds. What a real finger and the browser's own
// gestures do is checked in Chromium and on an iPhone. Anna is the Member on this device.

const groceries = listRow(1, 'Продукты', 'SHOPPING');
const market = listRow(2, 'Рынок', 'SHOPPING');
const school = childListRow(3, 'Школа', 'TODO');
const garage = listRow(4, 'Гараж', 'SHOPPING', { ownerId: boris.id });

beforeEach(() => {
  vi.useFakeTimers({
    toFake: ['setTimeout', 'clearTimeout', 'Date'],
    shouldAdvanceTime: true,
    now: new Date(2026, 10, 10, 12, 0),
  });
  document.cookie = 'XSRF-TOKEN=token-from-server';
  server.use(sessionHandler({ bootstrapRequired: false, member: anna }).handler);
  syncServer.seed('child', [masha]);
});
afterEach(() => {
  vi.useRealTimers();
});

function setUp() {
  return userEvent.setup({ advanceTimers: vi.advanceTimersByTime });
}

function pass(ms: number) {
  return act(() => vi.advanceTimersByTimeAsync(ms));
}

/** The row of the List `name`, also while its open menu hides the page from VoiceOver. */
function findRow(name: string) {
  return screen.findByRole('link', { name: new RegExp(name), hidden: true });
}

async function rightClick(user: UserEvent, name: string) {
  await user.pointer({ keys: '[MouseRight]', target: await findRow(name) });
}

/** Puts a finger on the row and keeps it there. */
async function hold(user: UserEvent, row: HTMLElement, ms: number) {
  await user.pointer({ keys: '[TouchA>]', target: row });
  await pass(ms);
}

/**
 * Lifts it: the touch still belongs to the row it began on, though the open menu has the rest of
 * the page out of reach (`pointer-events: none`), which user-event would refuse.
 */
function lift(user: UserEvent) {
  return user.setup({ pointerEventsCheck: 0 }).pointer('[/TouchA]');
}

/** The open menu's entries, once the Pins are read (with the Pin entry). */
async function entries() {
  await screen.findByRole('menuitem', { name: /главной/ });
  return screen.getAllByRole('menuitem').map((entry) => entry.textContent);
}

function pick(user: UserEvent, entry: string) {
  return user.click(screen.getByRole('menuitem', { name: entry }));
}

/** What lies over the page while a menu opened by touch is open, and takes the taps outside it. */
function overThePage(): Element {
  const over = document.querySelector('[data-menu-backdrop]');
  if (over === null) throw new Error('nothing lies over the page');
  return over;
}

/** The List `name` is deleted on another device, and its row has gone from this one. */
async function deletedElsewhere(name: string, id: string) {
  syncServer.change('list', id, 'deleted');
  reconnect();
  await waitFor(() => {
    expect(screen.queryByRole('link', { name: new RegExp(name), hidden: true })).toBeNull();
  });
}

function expectNoMenu() {
  expect(screen.queryByRole('menu')).not.toBeInTheDocument();
}

describe('The menu of a List’s row', () => {
  it.each([
    ['«Списки»', '/lists', groceries, 'Закрепить на главной'],
    ['«Закреплённые» on Home', '/', groceries, 'Открепить от главной'],
    ['a Child page', `/children/${masha.id}`, school, 'Закрепить на главной'],
  ])('has the entries of «⋯», in %s', async (_, path, list, pinEntry) => {
    syncServer.seed('list', [list]);
    if (path === '/') syncServer.seed('pin', [pinRow(1, list.id)]);
    const user = setUp();

    renderApp(path);
    await rightClick(user, list.name);

    expect(await entries()).toEqual(['Настройки', pinEntry, 'Удалить']);
  });

  it('has no «Удалить» for a Member who is not the Owner', async () => {
    syncServer.seed('list', [garage]);
    const user = setUp();

    renderApp('/lists');
    await rightClick(user, 'Гараж');

    expect(await entries()).toEqual(['Настройки', 'Закрепить на главной']);
  });

  it('holds only «Открепить от главной» on a pinned Goal list', async () => {
    const marathon = goalRow(1, 'Марафон', 2026);
    const steps = goalListRow(1, marathon);
    syncServer.seed('goals_profile', [goalsProfileRow(true)]);
    syncServer.seed('goal', [marathon]);
    syncServer.seed('list', [steps]);
    syncServer.seed('pin', [pinRow(1, steps.id)]);
    const user = setUp();

    renderApp('/');
    await rightClick(user, 'Марафон');

    expect(await entries()).toEqual(['Открепить от главной']);
  });
});

describe('Holding a finger on a List’s row', () => {
  beforeEach(() => {
    syncServer.seed('list', [groceries, market]);
  });

  it('opens the menu after half a second, marks the row, and lifting it opens nothing', async () => {
    const user = setUp();
    const app = renderApp('/lists');
    const row = await findRow('Продукты');

    await hold(user, row, 450);
    expectNoMenu();
    await pass(50);
    expect(await entries()).toEqual(['Настройки', 'Закрепить на главной', 'Удалить']);
    expect(row).toHaveAttribute('data-state', 'open');

    await lift(user);
    await pass(1_000);
    expect(screen.getByRole('menu')).toBeInTheDocument();
    expect(app.location()).toBe('/lists');
  });

  it('is a tap when it is short: the List opens, with no menu', async () => {
    const user = setUp();
    const app = renderApp('/lists');

    await hold(user, await findRow('Продукты'), 300);
    await lift(user);

    await screen.findByRole('heading', { level: 1, name: 'Продукты' });
    expect(app.location()).toBe(`/lists/${groceries.id}`);
    await pass(1_000);
    expectNoMenu();
  });

  it('opens no menu once the finger moves', async () => {
    const user = setUp();
    renderApp('/lists');
    const row = await findRow('Продукты');

    await user.pointer({ keys: '[TouchA>]', target: row, coords: { x: 100, y: 100 } });
    await pass(300);
    await user.pointer({ pointerName: 'TouchA', target: row, coords: { x: 100, y: 120 } });
    await pass(1_000);

    expectNoMenu();
  });

  it('still opens it when the finger only trembles', async () => {
    const user = setUp();
    renderApp('/lists');
    const row = await findRow('Продукты');

    await user.pointer({ keys: '[TouchA>]', target: row, coords: { x: 100, y: 100 } });
    await user.pointer({ pointerName: 'TouchA', target: row, coords: { x: 102, y: 103 } });
    await pass(500);

    expect(await screen.findByRole('menu')).toBeInTheDocument();
  });

  it('opens no menu once the browser starts to scroll', async () => {
    const user = setUp();
    renderApp('/lists');
    const row = await findRow('Продукты');

    await hold(user, row, 300);
    // The browser takes the touch over: user-event has no such gesture.
    fireEvent.pointerCancel(row);
    await pass(1_000);

    expectNoMenu();
  });

  it('keeps the browser’s own menu for a held link away', async () => {
    const user = setUp();
    renderApp('/lists');
    const row = await findRow('Продукты');

    await hold(user, row, 450);
    // Chrome on Android sends it for a held finger.
    const native = createEvent.contextMenu(row);
    fireEvent(row, native);
    expect(native.defaultPrevented).toBe(true);
    expectNoMenu();
    await pass(50);

    expect(await screen.findByRole('menu')).toBeInTheDocument();
  });

  it('takes a tap outside the menu to close it and nothing else', async () => {
    const user = setUp();
    const app = renderApp('/lists');
    const other = await findRow('Рынок');
    await hold(user, await findRow('Продукты'), 500);
    await screen.findByRole('menu');
    await lift(user);

    // The rows are out of reach: what lies over them takes the tap.
    await expect(user.pointer({ keys: '[TouchA]', target: other })).rejects.toThrow(
      /pointer-events/,
    );
    await user.pointer({ keys: '[TouchA>]', target: overThePage() });
    // Until the finger is up: closing sooner would leave the rest of the tap to the row under it.
    expect(screen.getByRole('menu')).toBeInTheDocument();
    await lift(user);

    await waitFor(expectNoMenu);
    expect(app.location()).toBe('/lists');
  });

  it('leaves the next tap on the row alone once the menu is closed', async () => {
    const user = setUp();
    const app = renderApp('/lists');
    const row = await findRow('Продукты');
    await hold(user, row, 500);
    await screen.findByRole('menu');
    await lift(user);
    await user.keyboard('{Escape}');
    await waitFor(expectNoMenu);

    await user.pointer({ keys: '[TouchA]', target: row });

    await screen.findByRole('heading', { level: 1, name: 'Продукты' });
    expect(app.location()).toBe(`/lists/${groceries.id}`);
  });

  it('keeps the menu open as the finger lifts, also after one dragged over the page before', async () => {
    const user = setUp();
    renderApp('/lists');
    const row = await findRow('Продукты');
    await hold(user, row, 500);
    await screen.findByRole('menu');
    await lift(user);
    // A finger that goes down beside the menu and slides away is no tap.
    fireEvent.pointerDown(overThePage());
    await user.keyboard('{Escape}');
    await waitFor(expectNoMenu);

    await hold(user, row, 500);
    await screen.findByRole('menu');
    // The browser gives the click of the lifted finger to what is under it by now.
    fireEvent.click(overThePage());
    await pass(100);

    expect(screen.getByRole('menu')).toBeInTheDocument();
  });

  it('opens no menu after the finger is up, also when the browser makes no tap of it', async () => {
    const user = setUp();
    renderApp('/lists');
    const row = await findRow('Продукты');

    await hold(user, row, 450);
    fireEvent.pointerUp(row);
    await pass(1_000);

    expectNoMenu();
  });

  it('opens no menu once a second finger is on the row', async () => {
    const user = setUp();
    renderApp('/lists');
    const row = await findRow('Продукты');

    await hold(user, row, 300);
    await user.pointer({ keys: '[TouchB>]', target: row });
    await pass(1_000);

    expectNoMenu();
  });

  it('opens one menu for two fingers on two rows', async () => {
    const user = setUp();
    renderApp('/lists');
    const row = await findRow('Продукты');
    const other = await findRow('Рынок');

    await user.pointer([
      { keys: '[TouchA>]', target: row },
      { keys: '[TouchB>]', target: other },
    ]);
    await pass(1_000);

    expect(row).toHaveAttribute('data-state', 'open');
    expect(other).toHaveAttribute('data-state', 'closed');
  });

  it('opens nothing for a row that goes away under the finger', async () => {
    const user = setUp();
    renderApp('/lists');
    await hold(user, await findRow('Продукты'), 300);

    await deletedElsewhere('Продукты', groceries.id);
    await pass(1_000);

    expectNoMenu();
  });

  it('gives the page back when the row goes away under its open menu', async () => {
    const user = setUp();
    const app = renderApp('/lists');
    await hold(user, await findRow('Продукты'), 500);
    await screen.findByRole('menu');
    await lift(user);

    await deletedElsewhere('Продукты', groceries.id);
    await waitFor(expectNoMenu);
    expect(document.querySelector('[data-menu-backdrop]')).toBeNull();
    // Refused while the page is out of reach.
    await user.click(await findRow('Рынок'));

    await screen.findByRole('heading', { level: 1, name: 'Рынок' });
    expect(app.location()).toBe(`/lists/${market.id}`);
  });

  it('has the iOS link preview and dragging the link off, with the menu closed and open', async () => {
    const user = setUp();
    renderApp('/lists');
    const row = await findRow('Продукты');
    // jsdom doesn't know the property, so it isn't in the `style` attribute.
    const callout = () => (row.style as unknown as Record<string, unknown>).WebkitTouchCallout;

    expect(callout()).toBe('none');
    expect(row).toHaveAttribute('draggable', 'false');
    await hold(user, row, 500);
    await screen.findByRole('menu');
    expect(callout()).toBe('none');
    expect(row).toHaveAttribute('draggable', 'false');
  });
});

describe('The menu of a List’s row from the keyboard', () => {
  it.each([
    ['the context-menu key', '{ContextMenu}'],
    ['Shift+F10', '{Shift>}{F10}{/Shift}'],
  ])('opens with %s, and Esc puts the focus back on the row', async (_, keys) => {
    syncServer.seed('list', [groceries]);
    const user = setUp();
    const app = renderApp('/lists');
    const row = await findRow('Продукты');
    act(() => {
      row.focus();
    });

    await user.keyboard(keys);
    expect(await entries()).toEqual(['Настройки', 'Закрепить на главной', 'Удалить']);
    await user.keyboard('{Escape}');

    await waitFor(expectNoMenu);
    await waitFor(() => {
      expect(row).toHaveFocus();
    });
    expect(app.location()).toBe('/lists');
  });

  it('moves with the arrows and picks with Enter', async () => {
    syncServer.seed('list', [groceries]);
    const user = setUp();
    renderApp('/lists');
    const row = await findRow('Продукты');
    act(() => {
      row.focus();
    });

    await user.keyboard('{ContextMenu}');
    await entries();
    await waitFor(() => {
      expect(screen.getByRole('menuitem', { name: 'Настройки' })).toHaveFocus();
    });
    await user.keyboard('{ArrowDown}');
    await waitFor(() => {
      expect(screen.getByRole('menuitem', { name: 'Закрепить на главной' })).toHaveFocus();
    });
    await user.keyboard('{Enter}');

    await waitFor(() => {
      expect(syncServer.operations('pin')).toHaveLength(1);
    });
  });
});

describe('What the menu of a List’s row does', () => {
  it('«Настройки» opens List settings, which go back to the List, and the List to «Списки»', async () => {
    syncServer.seed('list', [groceries]);
    const user = setUp();
    const app = renderApp('/lists');
    await rightClick(user, 'Продукты');
    await entries();
    await pick(user, 'Настройки');

    await screen.findByRole('heading', { level: 1, name: 'Настройки списка' });
    expect(app.location()).toBe(`/lists/${groceries.id}/settings`);
    await user.click(backLink());
    await screen.findByRole('heading', { level: 1, name: 'Продукты' });
    expect(backLink()).toHaveTextContent('Списки');
  });

  it('«Настройки» from «Закреплённые» leaves the List going back to Home', async () => {
    syncServer.seed('list', [groceries]);
    syncServer.seed('pin', [pinRow(1, groceries.id)]);
    const user = setUp();
    renderApp('/');
    await rightClick(user, 'Продукты');
    await entries();
    await pick(user, 'Настройки');

    await screen.findByRole('heading', { level: 1, name: 'Настройки списка' });
    await user.click(backLink());
    await screen.findByRole('heading', { level: 1, name: 'Продукты' });
    expect(backLink()).toHaveTextContent('Семья');
  });

  it('pins and unpins at once, with no connection too', async () => {
    syncServer.seed('list', [groceries]);
    const user = setUp();
    renderApp('/lists');
    await findRow('Продукты');
    await rightClick(user, 'Продукты');
    await entries();
    syncServer.goOffline();
    await pick(user, 'Закрепить на главной');
    await waitFor(expectNoMenu);

    await rightClick(user, 'Продукты');
    await screen.findByRole('menuitem', { name: 'Открепить от главной' });
    await pick(user, 'Открепить от главной');
    await waitFor(expectNoMenu);
    await rightClick(user, 'Продукты');
    expect(await entries()).toContain('Закрепить на главной');
    expect(syncServer.operations('pin')).toEqual([]);
    await pick(user, 'Закрепить на главной');

    syncServer.goOnline();
    reconnect();
    await waitFor(() => {
      expect(syncServer.operations('pin').at(-1)).toMatchObject({
        op: 'upsert',
        fields: { listId: groceries.id },
      });
    });
  });

  it('«Удалить» asks as «⋯» does, stays on the screen, and «Отменить» brings the row back', async () => {
    syncServer.seed('list', [groceries, market]);
    syncServer.seed('pin', [pinRow(1, groceries.id), pinRow(2, market.id)]);
    const user = setUp();
    const app = renderApp('/');
    await rightClick(user, 'Продукты');
    await entries();
    await pick(user, 'Удалить');

    const question = await screen.findByRole('dialog', {
      name: 'Удалить „Продукты“ со всем содержимым? Список пропадёт у вас обоих.',
    });
    await user.click(within(question).getByRole('button', { name: 'Удалить' }));

    const message = await screen.findByText('Список „Продукты“ удалён');
    expect(app.location()).toBe('/');
    expect(screen.queryByRole('link', { name: /Продукты/ })).not.toBeInTheDocument();
    expect(screen.getByRole('link', { name: /Рынок/ })).toBeInTheDocument();

    const toast = message.closest<HTMLElement>('[role="alert"]');
    if (toast === null) throw new Error('not in a message');
    await user.click(within(toast).getByRole('button', { name: 'Отменить' }));
    expect(await screen.findByRole('link', { name: /Продукты/ })).toBeInTheDocument();
    await pass(8_000);
    expect(syncServer.operations('list')).toEqual([]);
  });

  it.each([
    [
      '«Отменить»',
      (user: UserEvent) => user.click(screen.getByRole('button', { name: 'Отменить' })),
    ],
    ['Esc', (user: UserEvent) => user.keyboard('{Escape}')],
  ])('puts the focus back on the row after %s in the question', async (_, cancel) => {
    syncServer.seed('list', [groceries]);
    const user = setUp();
    renderApp('/lists');
    await rightClick(user, 'Продукты');
    await entries();
    await pick(user, 'Удалить');
    await screen.findByRole('dialog');
    await cancel(user);

    await waitFor(() => {
      expect(screen.queryByRole('dialog')).not.toBeInTheDocument();
    });
    await waitFor(async () => {
      expect(await findRow('Продукты')).toHaveFocus();
    });
    expect(syncServer.operations('list')).toEqual([]);
  });
});

describe('A row that is swiped (a Category’s)', () => {
  it('does nothing on a long press, and a right-click still opens its menu', async () => {
    syncServer.seed('list', [groceries]);
    syncServer.seed('category', [categoryRow(1, groceries.id, 'Овощи', 1)]);
    const user = setUp();
    renderApp(`/lists/${groceries.id}/categories`);
    const field = await screen.findByRole('textbox', { name: /Овощи/ });

    await hold(user, field, 2_000);
    expectNoMenu();
    await lift(user);
    await user.pointer({ keys: '[MouseRight]', target: field });
    await user.click(await screen.findByRole('menuitem', { name: 'Удалить' }));
    await screen.findByRole('dialog');
    await user.keyboard('{Escape}');

    await waitFor(() => {
      expect(field).toHaveFocus();
    });
  });
});
