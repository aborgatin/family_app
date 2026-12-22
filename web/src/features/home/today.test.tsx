import { screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import {
  anna,
  boris,
  childListRow,
  itemRow,
  listRow,
  masha,
  pinRow,
  sessionHandler,
} from '@/test/fixtures';
import { bringToForeground } from '@/test/foreground';
import { expectNoToday, expectToday, leaveHomeAndReturn, tickToday, todayRows } from '@/test/home';
import { backLink } from '@/test/navBar';
import { renderApp } from '@/test/renderApp';
import { server } from '@/test/server';
import { reconnect, syncServer } from '@/test/syncServer';

// «Сегодня» on Home (#209): what needs this Member's attention today, from the todo Lists and from
// Goals. Anna is the Member on this device; it is Tuesday 10 November 2026, 12:00.

const NOON = new Date(2026, 10, 10, 12, 0);

const chores = listRow(1, 'Дом', 'TODO');
const own = listRow(2, 'Моё', 'TODO', { visibility: 'PRIVATE' });

beforeEach(() => {
  vi.useFakeTimers({ toFake: ['Date'], now: NOON });
  document.cookie = 'XSRF-TOKEN=token-from-server';
  server.use(sessionHandler({ bootstrapRequired: false, member: anna }).handler);
});
afterEach(() => {
  vi.useRealTimers();
});

describe('Todo items in «Сегодня»', () => {
  it('are the open ones due today or overdue, of every todo List, overdue first, then by time, without a time last', async () => {
    const school = childListRow(3, 'Школа', 'TODO');
    syncServer.seed('child', [masha]);
    syncServer.seed('list', [chores, own, school]);
    syncServer.seed('item', [
      itemRow(1, chores.id, 'Полить цветы', { dueDate: '2026-11-10' }),
      itemRow(2, own.id, 'Позвонить', { dueDate: '2026-11-10', dueTime: '18:00' }),
      itemRow(3, school.id, 'Сдать деньги', { dueDate: '2026-11-09' }),
      itemRow(4, chores.id, 'Кран', { dueDate: '2026-11-02' }),
      itemRow(5, chores.id, 'Вынести мусор', { dueDate: '2026-11-10', dueTime: '09:00' }),
      itemRow(6, chores.id, 'Завтрашнее', { dueDate: '2026-11-11' }),
      itemRow(7, chores.id, 'Без срока'),
      itemRow(8, chores.id, 'Сделанное', { dueDate: '2026-11-10', done: true }),
    ]);

    renderApp('/');

    await expectToday([
      '○ Кран!2 нояб. · Дом',
      '○ Сдать деньги!Вчера · Школа',
      '○ Вынести мусор!Сегодня, 09:00 · Дом',
      '○ ПозвонитьСегодня, 18:00 · Моё',
      '○ Полить цветыСегодня · Дом',
    ]);
  });

  it('are assigned to this Member or to nobody', async () => {
    syncServer.seed('list', [chores]);
    syncServer.seed('item', [
      itemRow(1, chores.id, 'Моя', { dueDate: '2026-11-08', assigneeId: anna.id }),
      itemRow(2, chores.id, 'Бориса', { dueDate: '2026-11-08', assigneeId: boris.id }),
      itemRow(3, chores.id, 'Ничья', { dueDate: '2026-11-09' }),
    ]);

    renderApp('/');

    await expectToday(['○ Моя!8 нояб. · Дом', '○ Ничья!Вчера · Дом']);
  });
});

describe('Each Member', () => {
  const garage = listRow(4, 'Гараж', 'TODO', { ownerId: boris.id, visibility: 'PRIVATE' });

  // What the pull brings to each: the Shared list, and only their own Private one.
  it.each([
    [anna, own, ['○ Моя!Вчера · Дом', '○ Ничья!Вчера · Дом', '○ ЛичноеСегодня · Моё']],
    [boris, garage, ['○ Бориса!Вчера · Дом', '○ Ничья!Вчера · Дом', '○ ЛичноеСегодня · Гараж']],
  ])('sees their own rows: %o', async (member, privateList, rows) => {
    server.use(sessionHandler({ bootstrapRequired: false, member }).handler);
    syncServer.seed('list', [chores, privateList]);
    syncServer.seed('item', [
      itemRow(1, chores.id, 'Моя', { dueDate: '2026-11-09', assigneeId: anna.id }),
      itemRow(2, chores.id, 'Бориса', { dueDate: '2026-11-09', assigneeId: boris.id }),
      itemRow(3, chores.id, 'Ничья', { dueDate: '2026-11-09' }),
      itemRow(4, privateList.id, 'Личное', { dueDate: '2026-11-10' }),
    ]);

    renderApp('/');

    await expectToday(rows);
  });
});

describe('A tick in «Сегодня»', () => {
  const flowers = itemRow(1, chores.id, 'Полить цветы', { dueDate: '2026-11-09' });
  const rubbish = itemRow(2, chores.id, 'Вынести мусор', { dueDate: '2026-11-10' });

  beforeEach(() => {
    syncServer.seed('list', [chores]);
    syncServer.seed('item', [flowers, rubbish]);
  });

  it('marks the item Done for everyone and leaves it in its place, ticked; an untick puts it back', async () => {
    const user = userEvent.setup();
    renderApp('/');

    await tickToday(user, 'Полить цветы');
    await waitFor(() => {
      expect(syncServer.row('item', flowers.id)).toMatchObject({ done: true });
    });
    await expectToday(['● Полить цветыВчера · Дом', '○ Вынести мусорСегодня · Дом']);

    await tickToday(user, 'Полить цветы');
    await waitFor(() => {
      expect(syncServer.row('item', flowers.id)).toMatchObject({ done: false });
    });
    await expectToday(['○ Полить цветы!Вчера · Дом', '○ Вынести мусорСегодня · Дом']);
  });

  it('is gone from «Сегодня» once the Member leaves Home and comes back', async () => {
    const user = userEvent.setup();
    const app = renderApp('/');
    await tickToday(user, 'Полить цветы');
    await expectToday(['● Полить цветыВчера · Дом', '○ Вынести мусорСегодня · Дом']);

    await leaveHomeAndReturn(user);

    expect(app.location()).toBe('/');
    await expectToday(['○ Вынести мусорСегодня · Дом']);
  });

  it('makes a repeating item’s next occurrence, which shows on its own day', async () => {
    syncServer.change('item', flowers.id, { repeat: 'WEEKLY' });
    const user = userEvent.setup();
    renderApp('/');

    await tickToday(user, 'Полить цветы');
    await expectToday(['● Полить цветыВчера · Дом', '○ Вынести мусорСегодня · Дом']);

    vi.setSystemTime(new Date(2026, 10, 16, 12, 0));
    await leaveHomeAndReturn(user);
    await expectToday(['○ Вынести мусор!10 нояб. · Дом', '○ Полить цветыСегодня · Дом']);
  });

  it('works offline and is sent once the server is back', async () => {
    const user = userEvent.setup();
    renderApp('/');
    await expectToday(['○ Полить цветы!Вчера · Дом', '○ Вынести мусорСегодня · Дом']);
    syncServer.goOffline();

    await tickToday(user, 'Вынести мусор');
    await expectToday(['○ Полить цветы!Вчера · Дом', '● Вынести мусорСегодня · Дом']);

    reconnect();
    await waitFor(() => {
      expect(syncServer.row('item', rubbish.id)).toMatchObject({ done: true });
    });
  });

  it('is there when the app is opened offline', async () => {
    const first = renderApp('/');
    await expectToday(['○ Полить цветы!Вчера · Дом', '○ Вынести мусорСегодня · Дом']);
    first.unmount();
    const user = userEvent.setup();

    renderApp('/', { offline: true });

    await tickToday(user, 'Вынести мусор');
    await expectToday(['○ Полить цветы!Вчера · Дом', '● Вынести мусорСегодня · Дом']);
  });

  it('of the other Member takes the item away', async () => {
    renderApp('/');
    await expectToday(['○ Полить цветы!Вчера · Дом', '○ Вынести мусорСегодня · Дом']);

    syncServer.change('item', flowers.id, { done: true, doneById: boris.id });
    reconnect();

    await expectToday(['○ Вынести мусорСегодня · Дом']);
  });
});

describe('A row in «Сегодня»', () => {
  it('opens its item, whose List goes back to «Семья»', async () => {
    const flowers = itemRow(1, chores.id, 'Полить цветы', { dueDate: '2026-11-10' });
    syncServer.seed('list', [chores]);
    syncServer.seed('item', [flowers]);
    const user = userEvent.setup();
    const app = renderApp('/');

    await user.click(await screen.findByRole('link', { name: /Полить цветы/ }));
    expect(app.location()).toBe(`/lists/${chores.id}/items/${flowers.id}`);

    await user.click(backLink());
    await screen.findByRole('heading', { level: 1, name: 'Дом' });
    expect(backLink()).toHaveAccessibleName('Семья');
  });
});

describe('More than five todo items', () => {
  /** `count` items due today, «Дело 1» first. */
  function seedDue(count: number) {
    syncServer.seed('list', [chores]);
    syncServer.seed(
      'item',
      Array.from({ length: count }, (_, i) =>
        itemRow(i + 1, chores.id, `Дело ${String(i + 1)}`, { dueDate: '2026-11-10' }),
      ),
    );
  }
  const row = (n: number) => `○ Дело ${String(n)}Сегодня · Дом`;

  it('shows five and «Ещё 1» of six, which opens the rest in place', async () => {
    seedDue(6);
    const user = userEvent.setup();
    const app = renderApp('/');
    await expectToday([1, 2, 3, 4, 5].map(row).concat('Ещё 1'));

    await user.click(screen.getByRole('button', { name: 'Ещё 1' }));

    await expectToday([1, 2, 3, 4, 5, 6].map(row).concat('Свернуть'));
    expect(app.location()).toBe('/');
  });

  it('goes back to five with «Свернуть», and opens again', async () => {
    seedDue(7);
    const user = userEvent.setup();
    renderApp('/');
    await user.click(await screen.findByRole('button', { name: 'Ещё 2' }));

    await user.click(screen.getByRole('button', { name: 'Свернуть' }));
    await expectToday([1, 2, 3, 4, 5].map(row).concat('Ещё 2'));

    await user.click(screen.getByRole('button', { name: 'Ещё 2' }));
    await expectToday([1, 2, 3, 4, 5, 6, 7].map(row).concat('Свернуть'));
  });

  it('shows all of five, with neither «Ещё» nor «Свернуть»', async () => {
    seedDue(5);
    renderApp('/');
    await expectToday([1, 2, 3, 4, 5].map(row));
  });
});

describe('The section «Сегодня»', () => {
  it('is between «Разделы» and «Закреплённые»', async () => {
    syncServer.seed('list', [chores]);
    syncServer.seed('item', [itemRow(1, chores.id, 'Дело', { dueDate: '2026-11-10' })]);
    renderApp('/');
    await expectToday(['○ ДелоСегодня · Дом']);

    expect(
      screen.getAllByRole('heading', { level: 2 }).map((header) => header.textContent),
    ).toEqual(['Разделы', 'Сегодня', 'Закреплённые']);
  });

  it('shows an item of a Private list whatever Assignee it still has', async () => {
    // Made Private a moment ago: the server hasn't taken the Assignee off yet.
    syncServer.seed('list', [own]);
    syncServer.seed('item', [
      itemRow(1, own.id, 'Личное', { dueDate: '2026-11-10', assigneeId: boris.id }),
    ]);
    renderApp('/');
    await expectToday(['○ ЛичноеСегодня · Моё']);
  });

  it('is not there with nothing to show', async () => {
    syncServer.seed('list', [chores]);
    syncServer.seed('pin', [pinRow(1, chores.id)]);
    syncServer.seed('item', [itemRow(1, chores.id, 'Потом', { dueDate: '2026-11-11' })]);
    renderApp('/');

    await expectNoToday('Дом');
  });

  it('moves on to the new day when the app comes back to the foreground', async () => {
    syncServer.seed('list', [chores]);
    syncServer.seed('item', [
      itemRow(1, chores.id, 'Сегодняшнее', { dueDate: '2026-11-10' }),
      itemRow(2, chores.id, 'Завтрашнее', { dueDate: '2026-11-11' }),
    ]);
    renderApp('/');
    await expectToday(['○ СегодняшнееСегодня · Дом']);

    vi.setSystemTime(new Date(2026, 10, 11, 8, 0));
    bringToForeground();

    await expectToday(['○ Сегодняшнее!Вчера · Дом', '○ ЗавтрашнееСегодня · Дом']);
  });

  it('moves on at midnight while Home stays open, letting go of what was ticked the day before', async () => {
    vi.setSystemTime(new Date(2026, 10, 10, 23, 59, 59, 0));
    syncServer.seed('list', [chores]);
    syncServer.seed('item', [
      itemRow(1, chores.id, 'Сегодняшнее', { dueDate: '2026-11-10' }),
      itemRow(2, chores.id, 'Завтрашнее', { dueDate: '2026-11-11' }),
    ]);
    const user = userEvent.setup();
    renderApp('/');
    await tickToday(user, 'Сегодняшнее');
    await expectToday(['● СегодняшнееСегодня · Дом']);

    // Only `Date` is faked: the real timer set for a second later fires with the clock moved on.
    vi.setSystemTime(new Date(2026, 10, 11, 0, 0, 0, 0));
    await waitFor(
      () => {
        expect(todayRows()).toEqual(['○ ЗавтрашнееСегодня · Дом']);
      },
      { timeout: 3000 },
    );
  });
});
