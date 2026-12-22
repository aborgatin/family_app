import { act, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { anna, itemRow, listRow, pinRow, sessionHandler } from '@/test/fixtures';
import {
  areaRatingRow,
  checkInRow,
  goalListRow,
  goalRow,
  goalsProfileRow,
  habitRow,
  lifeAreaRow,
} from '@/test/goals';
import { expectToday, pinnedSection, tickToday, todayRows, todaySection } from '@/test/home';
import { renderApp } from '@/test/renderApp';
import { server } from '@/test/server';
import { reconnect, syncServer } from '@/test/syncServer';

// What «Сегодня» on Home (#209) shows from Goals: due steps, the Habits, the month to rate and the
// nearest step. Anna's Goals switch is on; it is Tuesday 10 November 2026, 12:00, unless a test
// says otherwise. Past the 7th, so nothing asks to rate October.

const chores = listRow(1, 'Дом', 'TODO');
const health = lifeAreaRow(1, 'Здоровье и спорт');
const marathon = goalRow(1, 'Марафон', 2026);
const steps = goalListRow(1, marathon);

beforeEach(() => {
  vi.useFakeTimers({ toFake: ['Date'], now: new Date(2026, 10, 10, 12, 0) });
  document.cookie = 'XSRF-TOKEN=token-from-server';
  server.use(sessionHandler({ bootstrapRequired: false, member: anna }).handler);
  syncServer.seed('goals_profile', [goalsProfileRow(true)]);
  syncServer.seed('life_area', [health]);
  syncServer.seed('goal', [marathon]);
  // Pinned: once «Дом» shows in «Закреплённые», the first pull has come.
  syncServer.seed('list', [chores, steps]);
  syncServer.seed('pin', [pinRow(1, chores.id)]);
});
afterEach(() => {
  vi.useRealTimers();
});

/** Waits for the first pull, then expects no «Сегодня». */
async function expectNoToday() {
  await within(await pinnedSection()).findByRole('link', { name: /Дом/ });
  await waitFor(() => {
    expect(todaySection()).toBeNull();
  });
}

describe('Goal steps due in «Сегодня»', () => {
  it('are there for an active Goal, under its name', async () => {
    const paused = goalRow(2, 'Испанский', 2026, { status: 'PAUSED' });
    const pausedSteps = goalListRow(2, paused);
    syncServer.seed('goal', [paused]);
    syncServer.seed('list', [pausedSteps]);
    syncServer.seed('item', [
      itemRow(1, steps.id, 'Купить кроссовки', { dueDate: '2026-11-10' }),
      itemRow(2, pausedSteps.id, 'Найти курсы', { dueDate: '2026-11-10' }),
      itemRow(3, pausedSteps.id, 'Сдать экзамен', { dueDate: '2026-12-10' }),
    ]);

    renderApp('/');

    await expectToday(['○ Купить кроссовкиСегодня · Марафон']);
  });
});

describe('The nearest Goal step', () => {
  it('is the earliest one that isn’t due yet, after the todo items, never one of them again', async () => {
    syncServer.seed('item', [
      itemRow(1, steps.id, 'Купить кроссовки', { dueDate: '2026-11-09' }),
      itemRow(2, steps.id, 'Пробежать 30 км', { dueDate: '2026-12-20' }),
      itemRow(3, steps.id, 'Записаться на забег', { dueDate: '2026-12-03' }),
      itemRow(4, steps.id, 'Без срока'),
      itemRow(5, steps.id, 'Выбрать забег', { dueDate: '2026-11-20', done: true }),
      itemRow(6, chores.id, 'Не шаг', { dueDate: '2026-11-12' }),
    ]);

    renderApp('/');

    await expectToday([
      '○ Купить кроссовки!Вчера · Марафон',
      '○ Записаться на забег3 дек. · Марафон',
    ]);
  });

  it('is not one hidden behind «Ещё N»', async () => {
    syncServer.seed('item', [
      ...[1, 2, 3, 4, 5].map((n) =>
        itemRow(n, chores.id, `Дело ${String(n)}`, { dueDate: '2026-11-09' }),
      ),
      itemRow(6, steps.id, 'Купить кроссовки', { dueDate: '2026-11-10' }),
    ]);

    renderApp('/');

    await expectToday([...[1, 2, 3, 4, 5].map((n) => `○ Дело ${String(n)}!Вчера · Дом`), 'Ещё 1']);
  });

  it('is ticked right there and stays, ticked; the next one shows after leaving Home', async () => {
    const enter = itemRow(1, steps.id, 'Записаться на забег', { dueDate: '2026-12-03' });
    syncServer.seed('item', [
      enter,
      itemRow(2, steps.id, 'Пробежать 30 км', { dueDate: '2026-12-20' }),
    ]);
    const user = userEvent.setup();
    renderApp('/');

    await tickToday(user, 'Записаться на забег');
    await expectToday(['● Записаться на забег3 дек. · Марафон']);
    await waitFor(() => {
      expect(syncServer.row('item', enter.id)).toMatchObject({ done: true });
    });

    await user.click(screen.getByRole('link', { name: 'Списки' }));
    await screen.findByRole('heading', { level: 1, name: 'Списки' });
    await user.click(screen.getByRole('link', { name: 'Главная' }));
    await expectToday(['○ Пробежать 30 км20 дек. · Марафон']);
  });

  it('opens its item', async () => {
    const enter = itemRow(1, steps.id, 'Записаться на забег', { dueDate: '2026-12-03' });
    syncServer.seed('item', [enter]);
    const user = userEvent.setup();
    const app = renderApp('/');

    await user.click(await screen.findByRole('link', { name: /Записаться на забег/ }));

    expect(app.location()).toBe(`/lists/${steps.id}/items/${enter.id}`);
  });
});

describe('The Habits', () => {
  const water = habitRow(1, 'Вода');
  const run = habitRow(2, 'Бег', { period: 'WEEK', timesPerPeriod: 2 });
  const read = habitRow(3, 'Читать', { period: 'MONTH', timesPerPeriod: 8 });

  it('are one row counting the active ones done: checked in today, or as often as their period asks', async () => {
    syncServer.seed('habit', [water, run, read, habitRow(4, 'Старая', { stopped: true })]);
    syncServer.seed('check_in', [
      // Not today for the daily one, 1 of 2 this week, 1 of 8 this month: none is done yet.
      checkInRow(water, '2026-11-09'),
      checkInRow(run, '2026-11-09'),
      checkInRow(read, '2026-11-02'),
    ]);
    const user = userEvent.setup();
    const app = renderApp('/');
    await expectToday(['Привычки: 0 из 3']);

    // Checked in today, though only 2 of its 8 times this month.
    syncServer.seed('check_in', [checkInRow(read, '2026-11-10')]);
    reconnect();
    await expectToday(['Привычки: 1 из 3']);

    await user.click(screen.getByRole('link', { name: 'Привычки: 1 из 3' }));
    expect(app.location()).toBe('/goals');
  });

  it.each([
    ['weekly', run, ['2026-11-11', '2026-11-12'], new Date(2026, 10, 13, 12, 0)],
    [
      'monthly',
      { ...read, timesPerPeriod: 2 },
      ['2026-11-01', '2026-11-02'],
      new Date(2026, 10, 30, 12, 0),
    ],
  ])('count a %s one that has reached its target', async (_, habit, days, now) => {
    vi.setSystemTime(now);
    syncServer.seed('habit', [water, habit]);
    syncServer.seed(
      'check_in',
      days.map((day) => checkInRow(habit, day)),
    );

    renderApp('/');

    await expectToday(['Привычки: 1 из 2']);
  });

  it('go once all are done, and come back the next day', async () => {
    syncServer.seed('habit', [water]);
    syncServer.seed('check_in', [checkInRow(water, '2026-11-10')]);
    renderApp('/');
    await expectNoToday();

    vi.setSystemTime(new Date(2026, 10, 11, 8, 0));
    act(() => {
      document.dispatchEvent(new Event('visibilitychange'));
    });

    await expectToday(['Привычки: 0 из 1']);
  });
});

describe('The month to rate', () => {
  beforeEach(() => {
    vi.setSystemTime(new Date(2026, 11, 7, 12, 0));
  });

  it('is asked for in the first week, together with the nearest step, and opens its Monthly review', async () => {
    syncServer.seed('item', [
      itemRow(1, steps.id, 'Записаться на забег', { dueDate: '2026-12-20' }),
    ]);
    syncServer.seed('habit', [habitRow(1, 'Вода')]);
    const user = userEvent.setup();
    const app = renderApp('/');
    await expectToday([
      'Привычки: 0 из 1',
      'Оцените ноябрь',
      '○ Записаться на забег20 дек. · Марафон',
    ]);

    await user.click(screen.getByRole('link', { name: 'Оцените ноябрь' }));

    expect(app.location()).toBe('/goals/reviews/2026-11');
  });

  it('goes once the month has an Area rating', async () => {
    renderApp('/');
    await expectToday(['Оцените ноябрь']);

    syncServer.seed('area_rating', [areaRatingRow(health, '2026-11', 7)]);
    reconnect();

    await expectNoToday();
  });

  it('is not asked for from the 8th', async () => {
    vi.setSystemTime(new Date(2026, 11, 8, 12, 0));
    renderApp('/');
    await expectNoToday();
  });
});

describe('Opening the app', () => {
  it('shows the section at once as it is, no row flashing while the local store is read', async () => {
    vi.setSystemTime(new Date(2026, 11, 3, 12, 0));
    const water = habitRow(1, 'Вода');
    syncServer.seed('area_rating', [areaRatingRow(health, '2026-11', 7)]);
    syncServer.seed('habit', [water, habitRow(2, 'Бег')]);
    syncServer.seed('check_in', [checkInRow(water, '2026-12-03')]);
    syncServer.seed('item', [
      itemRow(1, steps.id, 'Купить кроссовки', { dueDate: '2026-12-03' }),
      itemRow(2, steps.id, 'Записаться на забег', { dueDate: '2026-12-20' }),
    ]);
    const rows = [
      '○ Купить кроссовкиСегодня · Марафон',
      'Привычки: 1 из 2',
      '○ Записаться на забег20 дек. · Марафон',
    ];
    const first = renderApp('/');
    await expectToday(rows);
    first.unmount();

    const seen = new Set<string>();
    const observer = new MutationObserver(() => {
      if (todaySection() !== null) seen.add(todayRows().join('\n'));
    });
    observer.observe(document.body, { childList: true, subtree: true, characterData: true });
    renderApp('/');
    await expectToday(rows);
    observer.disconnect();

    expect([...seen]).toEqual([rows.join('\n')]);
  });
});

describe('With the Goals switch off', () => {
  it('nothing from Goals shows', async () => {
    vi.setSystemTime(new Date(2026, 11, 3, 12, 0));
    syncServer.seed('goals_profile', [goalsProfileRow(false)]);
    syncServer.seed('habit', [habitRow(1, 'Вода')]);
    syncServer.seed('item', [
      itemRow(1, chores.id, 'Дело', { dueDate: '2026-12-03' }),
      itemRow(2, steps.id, 'Купить кроссовки', { dueDate: '2026-12-03' }),
      itemRow(3, steps.id, 'Записаться на забег', { dueDate: '2026-12-20' }),
    ]);

    renderApp('/');

    await expectToday(['○ ДелоСегодня · Дом']);
  });
});
