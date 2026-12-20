import { screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import {
  anna,
  boris,
  invitesHandler,
  itemRow,
  membersHandler,
  sessionHandler,
} from '@/test/fixtures';
import { goalListRow, goalRow, goalsProfileRow, lifeAreaRow, numberGoalRow } from '@/test/goals';
import { renderApp } from '@/test/renderApp';
import { server } from '@/test/server';
import { syncServer } from '@/test/syncServer';

// A Goal's years (spec #151, ticket #159): the hub's year switcher, and «Перенести в <год>» on
// the Goal page, which copies the Goal and its open steps into next year.

const JUNE_10 = new Date(2026, 5, 10, 10, 0);
const NOVEMBER_1 = new Date(2026, 10, 1, 0, 1);

function optionsOf(select: HTMLElement) {
  return within(select)
    .getAllByRole('option')
    .map((option) => option.textContent);
}

const health = lifeAreaRow(1, 'Здоровье и спорт');

beforeEach(() => {
  vi.useFakeTimers({ toFake: ['Date'], now: JUNE_10 });
  document.cookie = 'XSRF-TOKEN=token-from-server';
  server.use(sessionHandler({ bootstrapRequired: false, member: anna }).handler);
  server.use(membersHandler([anna, boris]), invitesHandler([]));
  syncServer.seed('goals_profile', [goalsProfileRow(true)]);
  syncServer.seed('life_area', [health]);
});
afterEach(() => {
  vi.useRealTimers();
  document.cookie = 'XSRF-TOKEN=; expires=Thu, 01 Jan 1970 00:00:00 GMT';
});

describe('The hub’s year switcher', () => {
  it('offers the years with Goals plus this year, without next year before November', async () => {
    syncServer.seed('goal', [goalRow(1, 'Старая', 2024), goalRow(2, 'Эта', 2026)]);

    renderApp('/goals');

    const year = await screen.findByRole('combobox', { name: 'Год' });
    await waitFor(() => {
      expect(optionsOf(year)).toEqual(['2024', '2026']);
    });
    expect(year).toHaveDisplayValue('2026');
  });

  it('offers next year too from November 1st', async () => {
    vi.setSystemTime(NOVEMBER_1);
    syncServer.seed('goal', [goalRow(1, 'Старая', 2024), goalRow(2, 'Эта', 2026)]);

    renderApp('/goals');

    const year = await screen.findByRole('combobox', { name: 'Год' });
    await waitFor(() => {
      expect(optionsOf(year)).toEqual(['2024', '2026', '2027']);
    });
    expect(year).toHaveDisplayValue('2026');
  });

  it('offers next year before November once it has Goals', async () => {
    syncServer.seed('goal', [goalRow(1, 'Марафон', 2027)]);

    renderApp('/goals');

    const year = await screen.findByRole('combobox', { name: 'Год' });
    await waitFor(() => {
      expect(optionsOf(year)).toEqual(['2026', '2027']);
    });
  });

  it('shows the chosen year’s Goals', async () => {
    syncServer.seed('goal', [goalRow(1, 'Старая', 2024), goalRow(2, 'Эта', 2026)]);
    const user = userEvent.setup();
    renderApp('/goals');
    await screen.findByRole('link', { name: /Эта/ });

    await user.selectOptions(await screen.findByRole('combobox', { name: 'Год' }), '2024');

    const region = await screen.findByRole('region', { name: 'Цели 2024' });
    expect(within(region).getByRole('link', { name: /Старая/ })).toBeInTheDocument();
    expect(within(region).queryByRole('link', { name: /Эта/ })).not.toBeInTheDocument();
  });

  it('adds a new Goal to this year while a past year is shown, which takes no new Goals', async () => {
    vi.setSystemTime(NOVEMBER_1);
    syncServer.seed('goal', [goalRow(1, 'Старая', 2024)]);
    const user = userEvent.setup();
    renderApp('/goals');
    await user.selectOptions(await screen.findByRole('combobox', { name: 'Год' }), '2024');

    await user.click(await screen.findByRole('button', { name: '+ Новая цель' }));

    const sheet = await screen.findByRole('dialog', { name: 'Новая цель' });
    expect(within(sheet).getByRole('radio', { name: '2026' })).toBeChecked();
  });

  it('adds a new Goal to this year with no «Год» before November, whatever year is shown', async () => {
    syncServer.seed('goal', [goalRow(1, 'Старая', 2024), goalRow(2, 'Марафон', 2027)]);
    const user = userEvent.setup();
    renderApp('/goals');
    await user.selectOptions(await screen.findByRole('combobox', { name: 'Год' }), '2027');

    await user.click(await screen.findByRole('button', { name: '+ Новая цель' }));

    const sheet = await screen.findByRole('dialog', { name: 'Новая цель' });
    expect(within(sheet).queryByRole('radiogroup', { name: 'Год' })).not.toBeInTheDocument();
    await user.type(within(sheet).getByRole('textbox', { name: 'Название' }), 'Читать');
    await user.selectOptions(
      within(sheet).getByRole('combobox', { name: 'Как считать' }),
      'Без прогресса',
    );
    await user.click(within(sheet).getByRole('button', { name: 'Готово' }));

    await waitFor(() => {
      expect(syncServer.operations('goal').map((operation) => operation.fields)).toEqual([
        { year: 2026, name: 'Читать', status: 'ACTIVE', progressKind: 'NONE' },
      ]);
    });
  });
});

describe('«Перенести в <год>»', () => {
  const weight = numberGoalRow(
    1,
    'Вес 80',
    2026,
    { start: 90, target: 80, current: 85.5, unit: 'кг' },
    { why: 'Здоровье', lifeAreaId: health.id },
  );
  const weightSteps = goalListRow(1, weight);

  it('copies the Goal into next year, its start the current value, with its open steps without Due dates', async () => {
    vi.setSystemTime(NOVEMBER_1);
    syncServer.seed('goal', [weight]);
    syncServer.seed('list', [weightSteps]);
    syncServer.seed('item', [
      itemRow(1, weightSteps.id, 'Записаться в зал', {
        creatorId: anna.id,
        dueDate: '2026-06-20',
        dueTime: '09:00',
        description: 'Рядом с домом',
      }),
      itemRow(2, weightSteps.id, 'Купить весы', {
        creatorId: anna.id,
        done: true,
        doneById: anna.id,
      }),
      itemRow(3, weightSteps.id, 'Меньше сладкого', { creatorId: anna.id }),
    ]);
    const user = userEvent.setup();
    const app = renderApp(`/goals/${weight.id}`);

    await user.click(await screen.findByRole('button', { name: 'Перенести в 2027' }));

    await waitFor(() => {
      expect(syncServer.operations('item')).toHaveLength(2);
    });
    const [goal] = syncServer.operations('goal');
    const [list] = syncServer.operations('list');
    expect(goal?.fields).toEqual({
      year: 2027,
      name: 'Вес 80',
      why: 'Здоровье',
      lifeAreaId: health.id,
      status: 'ACTIVE',
      progressKind: 'NUMBER',
      start: 85.5,
      target: 80,
      current: 85.5,
      unit: 'кг',
    });
    expect(goal?.id).not.toBe(weight.id);
    expect(list?.fields).toEqual({
      name: 'Задачи',
      kind: 'TODO',
      visibility: 'PRIVATE',
      goalId: goal?.id,
    });
    expect(list?.id).not.toBe(weightSteps.id);
    expect(syncServer.operations('item').map((operation) => operation.fields)).toEqual([
      { listId: list?.id, text: 'Записаться в зал', description: 'Рядом с домом' },
      { listId: list?.id, text: 'Меньше сладкого' },
    ]);
    // One Outbox batch: the Goal, its Goal list, then its steps, so none is left without the rest.
    const push = syncServer.pushes.find(({ operations }) =>
      operations.some(({ table }) => table === 'goal'),
    );
    expect(push?.operations.map(({ table }) => table)).toEqual(['goal', 'list', 'item', 'item']);
    // The original is left as it is; the new Goal's page opens.
    expect(syncServer.row('goal', weight.id)).toMatchObject({ year: 2026, current: 85.5 });
    await waitFor(() => {
      expect(app.location()).toBe(`/goals/${String(goal?.id)}`);
    });
    expect(await screen.findByRole('heading', { name: 'Вес 80' })).toBeInTheDocument();
  });

  it('copies the Goal once when tapped twice quickly', async () => {
    vi.setSystemTime(NOVEMBER_1);
    syncServer.seed('goal', [weight]);
    syncServer.seed('list', [weightSteps]);
    syncServer.seed('item', [
      itemRow(1, weightSteps.id, 'Меньше сладкого', { creatorId: anna.id }),
    ]);
    const user = userEvent.setup();
    const app = renderApp(`/goals/${weight.id}`);

    await user.dblClick(await screen.findByRole('button', { name: 'Перенести в 2027' }));

    await waitFor(() => {
      expect(app.location()).not.toBe(`/goals/${weight.id}`);
    });
    await waitFor(() => {
      expect(syncServer.operations('item').length).toBeGreaterThanOrEqual(1);
    });
    expect(syncServer.operations('goal')).toHaveLength(1);
    expect(syncServer.operations('list')).toHaveLength(1);
  });

  it('copies last year’s Goal into this year before November too, one without progress with no numbers', async () => {
    const reading = goalRow(2, 'Читать', 2025, { status: 'DROPPED' });
    syncServer.seed('goal', [reading]);
    syncServer.seed('list', [goalListRow(2, reading)]);
    const user = userEvent.setup();
    renderApp(`/goals/${reading.id}`);

    await user.click(await screen.findByRole('button', { name: 'Перенести в 2026' }));

    await waitFor(() => {
      expect(syncServer.operations('goal').map((operation) => operation.fields)).toEqual([
        { year: 2026, name: 'Читать', status: 'ACTIVE', progressKind: 'NONE' },
      ]);
    });
    expect(syncServer.operations('item')).toEqual([]);
  });

  it('is not offered for this year’s Goal before November', async () => {
    syncServer.seed('goal', [weight]);
    syncServer.seed('list', [weightSteps]);

    renderApp(`/goals/${weight.id}`);

    expect(await screen.findByRole('button', { name: 'Удалить' })).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: /Перенести/ })).not.toBeInTheDocument();
  });

  it('is not offered for next year’s Goal', async () => {
    const next = goalRow(3, 'Марафон', 2027);
    syncServer.seed('goal', [next]);
    syncServer.seed('list', [goalListRow(3, next)]);

    renderApp(`/goals/${next.id}`);

    expect(await screen.findByRole('button', { name: 'Удалить' })).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: /Перенести/ })).not.toBeInTheDocument();
  });
});
