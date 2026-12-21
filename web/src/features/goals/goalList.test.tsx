import { screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import {
  anna,
  boris,
  invitesHandler,
  itemRow,
  listRow,
  pinRow,
  membersHandler,
  sessionHandler,
} from '@/test/fixtures';
import { areaRatingRow, goalListRow, goalRow, goalsProfileRow, lifeAreaRow } from '@/test/goals';
import { upgradeStoreFrom } from '@/test/olderStore';
import { renderApp } from '@/test/renderApp';
import { server } from '@/test/server';
import { syncServer } from '@/test/syncServer';

// The Goal list (spec #151, ticket #158): every Goal's steps, «Задачи» on its Goal page, a Private
// Todo list made with the Goal, never on Home, its Items without a Repeat; the Progress kind «По
// задачам»; and the Goal's delete taking its steps.

const JUNE_10 = new Date(2026, 5, 10, 10, 0);

const health = lifeAreaRow(1, 'Здоровье и спорт');

beforeEach(() => {
  vi.useFakeTimers({ toFake: ['Date'], now: JUNE_10 });
  document.cookie = 'XSRF-TOKEN=token-from-server';
  server.use(sessionHandler({ bootstrapRequired: false, member: anna }).handler);
  server.use(membersHandler([anna, boris]), invitesHandler([]));
  syncServer.seed('member', [
    { id: anna.id, displayName: 'Анна', grammaticalGender: 'FEMININE' },
    { id: boris.id, displayName: 'Борис', grammaticalGender: 'MASCULINE' },
  ]);
  syncServer.seed('goals_profile', [goalsProfileRow(true)]);
  syncServer.seed('life_area', [health]);
});
afterEach(() => {
  vi.useRealTimers();
  document.cookie = 'XSRF-TOKEN=; expires=Thu, 01 Jan 1970 00:00:00 GMT';
});

const marathon = goalRow(1, 'Марафон', 2026);
const steps = goalListRow(1, marathon);

/** Steps in the Goal list `list`: these open ones, then these Done ones (done yesterday). */
function seedSteps(open: string[], done: string[] = [], list = steps) {
  const items = [
    ...open.map((text, index) => itemRow(index + 1, list.id, text, { creatorId: anna.id })),
    ...done.map((text, index) =>
      itemRow(open.length + index + 1, list.id, text, {
        creatorId: anna.id,
        done: true,
        doneById: anna.id,
        doneAt: new Date(2026, 5, 9, 12).toISOString(),
      }),
    ),
  ];
  if (items.length > 0) syncServer.seed('item', items);
  return items;
}

/** The Goal page's «Задачи». */
async function stepsSection() {
  return screen.findByRole('region', { name: 'Задачи' });
}

describe('A new Goal', () => {
  async function createGoal(kind: string) {
    const user = userEvent.setup();
    renderApp('/goals');
    await user.click(await screen.findByRole('button', { name: '+ Новая цель' }));
    const sheet = await screen.findByRole('dialog', { name: 'Новая цель' });
    await user.type(within(sheet).getByRole('textbox', { name: 'Название' }), 'Ремонт');
    await user.selectOptions(within(sheet).getByRole('combobox', { name: 'Как считать' }), kind);
    await user.click(within(sheet).getByRole('button', { name: 'Готово' }));
  }

  it('gets its Goal list, a Private Todo list, sent after the Goal', async () => {
    await createGoal('Без прогресса');

    await waitFor(() => {
      expect(syncServer.operations('list')).toHaveLength(1);
    });
    const [goal] = syncServer.operations('goal');
    expect(syncServer.operations('list')).toEqual([
      {
        table: 'list',
        id: expect.any(String) as string,
        op: 'upsert',
        fields: { name: 'Задачи', kind: 'TODO', visibility: 'PRIVATE', goalId: goal?.id },
      },
    ]);
    // One Outbox batch, so neither is ever left without the other: the same push, Goal first.
    const push = syncServer.pushes.find(({ operations }) =>
      operations.some(({ table }) => table === 'goal'),
    );
    expect(push?.operations.map(({ table }) => table)).toEqual(['goal', 'list']);
  });

  it('can be measured «По задачам»', async () => {
    await createGoal('По задачам');

    await waitFor(() => {
      expect(syncServer.operations('goal').map((operation) => operation.fields)).toEqual([
        { year: 2026, name: 'Ремонт', status: 'ACTIVE', progressKind: 'BY_TASKS' },
      ]);
    });
  });
});

describe('«Задачи» on the Goal page', () => {
  it('lists the steps, open ones with their toggle', async () => {
    syncServer.seed('goal', [marathon]);
    syncServer.seed('list', [steps]);
    seedSteps(['Записаться на забег', 'Купить кроссовки']);

    renderApp(`/goals/${marathon.id}`);

    const section = await stepsSection();
    expect(
      await within(section).findByRole('checkbox', { name: 'Выполнено «Записаться на забег»' }),
    ).toBeInTheDocument();
    expect(
      within(section).getByRole('checkbox', { name: 'Выполнено «Купить кроссовки»' }),
    ).toBeInTheDocument();
  });

  it('says there are none yet, and adds one with «+ Добавить» into the Goal list', async () => {
    syncServer.seed('goal', [marathon]);
    syncServer.seed('list', [steps]);
    const user = userEvent.setup();
    renderApp(`/goals/${marathon.id}`);

    const section = await stepsSection();
    expect(await screen.findByText('Задач пока нет')).toBeInTheDocument();
    await user.type(
      within(section).getByRole('textbox', { name: '+ Добавить' }),
      'Записаться на забег{Enter}',
    );

    await waitFor(() => {
      expect(syncServer.operations('item').map((operation) => operation.fields)).toEqual([
        { listId: steps.id, text: 'Записаться на забег' },
      ]);
    });
  });

  it('opens a step on the item screen with its Due date and no Repeat, back to the Goal', async () => {
    syncServer.seed('goal', [marathon]);
    syncServer.seed('list', [steps]);
    const [race] = seedSteps(['Записаться на забег']);
    if (race === undefined) throw new Error('no step');
    const user = userEvent.setup();
    const app = renderApp(`/lists/${steps.id}/items/${race.id}`);

    expect(await screen.findByRole('heading', { name: 'Задача' })).toBeInTheDocument();
    expect(await screen.findByLabelText('Срок')).toBeInTheDocument();
    expect(screen.queryByRole('combobox', { name: 'Повтор' })).not.toBeInTheDocument();
    expect(screen.queryByText('Задачи', { selector: 'a *, a' })).not.toBeInTheDocument();

    await user.click(screen.getByRole('link', { name: /Марафон/ }));
    expect(app.location()).toBe(`/goals/${marathon.id}`);
  });

  it('is there for a Goal of another year too', async () => {
    const old = goalRow(2, 'Бег', 2025);
    const oldSteps = goalListRow(2, old);
    syncServer.seed('goal', [old]);
    syncServer.seed('list', [oldSteps]);
    seedSteps(['Пробежать 10 км'], [], oldSteps);

    renderApp(`/goals/${old.id}`);

    expect(
      await within(await stepsSection()).findByRole('checkbox', {
        name: 'Выполнено «Пробежать 10 км»',
      }),
    ).toBeInTheDocument();
  });
});

describe('Goal lists elsewhere', () => {
  it('are not on Home unless pinned, which still shows the pinned Lists', async () => {
    syncServer.seed('goal', [marathon]);
    const chores = listRow(2, 'Дела', 'TODO', { visibility: 'PRIVATE' });
    syncServer.seed('list', [steps, chores]);
    syncServer.seed('pin', [pinRow(1, chores.id)]);

    renderApp('/');

    expect(await screen.findByRole('link', { name: /Дела/ })).toBeInTheDocument();
    expect(screen.queryByRole('link', { name: /Задачи/ })).not.toBeInTheDocument();
  });

  it('take the List screen to their Goal page', async () => {
    syncServer.seed('goal', [marathon]);
    syncServer.seed('list', [steps]);

    const app = renderApp(`/lists/${steps.id}`);

    await waitFor(() => {
      expect(app.location()).toBe(`/goals/${marathon.id}`);
    });
  });

  it('take the List settings, which offer no Visibility, to their Goal page', async () => {
    syncServer.seed('goal', [marathon]);
    syncServer.seed('list', [steps]);

    const app = renderApp(`/lists/${steps.id}/settings`);

    await waitFor(() => {
      expect(app.location()).toBe(`/goals/${marathon.id}`);
    });
    expect(screen.queryByRole('radiogroup', { name: 'Видимость' })).not.toBeInTheDocument();
  });
});

describe('The Home row «Цели и сферы»', () => {
  const paused = goalRow(4, 'Ремонт', 2026, { status: 'PAUSED' });
  const pausedSteps = goalListRow(4, paused);

  /** The Home row «Цели и сферы». */
  async function homeRow() {
    return screen.findByRole('link', { name: /^Цели и сферы/ });
  }

  it('shows the earliest open step with a Due date of an active Goal, overdue included', async () => {
    syncServer.seed('goal', [marathon, paused]);
    syncServer.seed('list', [steps, pausedSteps]);
    syncServer.seed('item', [
      itemRow(1, steps.id, 'Купить кроссовки', { creatorId: anna.id, dueDate: '2026-06-20' }),
      itemRow(2, steps.id, 'Записаться на забег', { creatorId: anna.id, dueDate: '2026-06-05' }),
      itemRow(3, steps.id, 'Без срока', { creatorId: anna.id }),
      itemRow(4, steps.id, 'Уже сделано', {
        creatorId: anna.id,
        dueDate: '2026-06-01',
        done: true,
        doneById: anna.id,
      }),
      itemRow(5, pausedSteps.id, 'Купить обои', { creatorId: anna.id, dueDate: '2026-06-02' }),
    ]);

    renderApp('/');

    expect(
      await within(await homeRow()).findByText('Записаться на забег · 5 июн.'),
    ).toBeInTheDocument();
  });

  it('has no subtitle without such a step', async () => {
    syncServer.seed('goal', [marathon, paused]);
    const chores = listRow(2, 'Дела', 'TODO');
    syncServer.seed('list', [steps, pausedSteps, chores]);
    syncServer.seed('pin', [pinRow(1, chores.id)]);
    syncServer.seed('item', [
      itemRow(1, steps.id, 'Без срока', { creatorId: anna.id }),
      itemRow(2, pausedSteps.id, 'Купить обои', { creatorId: anna.id, dueDate: '2026-06-02' }),
      itemRow(3, chores.id, 'Позвонить маме', { dueDate: '2026-06-02' }),
    ]);

    renderApp('/');

    // The first pull has come: its pinned List is on Home.
    await screen.findByRole('link', { name: /Дела/ });
    expect((await homeRow()).textContent).toBe('Цели и сферы');
  });
});

describe('The Home row in the first week of a month (ticket #163)', () => {
  const DECEMBER_3 = new Date(2026, 11, 3, 10, 0);

  beforeEach(() => {
    vi.setSystemTime(DECEMBER_3);
    syncServer.seed('goal', [marathon]);
    syncServer.seed('list', [steps]);
    syncServer.seed('item', [
      itemRow(1, steps.id, 'Купить кроссовки', { creatorId: anna.id, dueDate: '2026-12-05' }),
    ]);
  });

  async function homeRow() {
    return screen.findByRole('link', { name: /^Цели и сферы/ });
  }

  it('asks to rate last month while it has no rating, over the nearest step, even with the Notifications switch off', async () => {
    renderApp('/');

    expect(await within(await homeRow()).findByText('Оцените ноябрь')).toBeInTheDocument();
    expect(within(await homeRow()).queryByText(/Купить кроссовки/)).not.toBeInTheDocument();
  });

  it('shows the nearest step once last month has a rating', async () => {
    syncServer.seed('area_rating', [areaRatingRow(health, '2026-11', 7)]);

    renderApp('/');

    expect(
      await within(await homeRow()).findByText('Купить кроссовки · 5 дек.'),
    ).toBeInTheDocument();
    expect(within(await homeRow()).queryByText('Оцените ноябрь')).not.toBeInTheDocument();
  });

  it('asks no more after the 7th', async () => {
    vi.setSystemTime(new Date(2026, 11, 8, 10, 0));
    syncServer.seed('item', [
      itemRow(1, steps.id, 'Купить кроссовки', { creatorId: anna.id, dueDate: '2026-12-10' }),
    ]);

    renderApp('/');

    expect(
      await within(await homeRow()).findByText('Купить кроссовки · 10 дек.'),
    ).toBeInTheDocument();
  });

  it('asks on the 7th, and about December in the first week of January', async () => {
    vi.setSystemTime(new Date(2027, 0, 7, 10, 0));
    syncServer.seed('area_rating', [areaRatingRow(health, '2026-11', 7)]);

    renderApp('/');

    expect(await within(await homeRow()).findByText('Оцените декабрь')).toBeInTheDocument();
  });
});

describe('«По задачам»', () => {
  const repairs = goalRow(3, 'Ремонт', 2026, { progressKind: 'BY_TASKS' });
  const repairSteps = goalListRow(3, repairs);

  it('counts Done steps out of all of them, hidden ones included: «3 из 8 задач»', async () => {
    syncServer.seed('goal', [repairs]);
    syncServer.seed('list', [
      { ...repairSteps, doneHiddenAt: new Date(2026, 5, 9, 13).toISOString() },
    ]);
    seedSteps(
      ['Обои', 'Пол', 'Свет', 'Двери', 'Окна'],
      ['Смета', 'Мастер', 'Материалы'],
      repairSteps,
    );

    renderApp(`/goals/${repairs.id}`);

    const progress = await screen.findByRole('region', { name: 'Прогресс' });
    expect(await within(progress).findByText('3 из 8 задач')).toBeInTheDocument();
    expect(within(progress).getByText('37 %')).toBeInTheDocument();
  });

  it('is 0 % with no steps', async () => {
    syncServer.seed('goal', [repairs]);
    syncServer.seed('list', [repairSteps]);

    renderApp(`/goals/${repairs.id}`);

    const progress = await screen.findByRole('region', { name: 'Прогресс' });
    expect(await within(progress).findByText('0 из 0 задач')).toBeInTheDocument();
    expect(within(progress).getByText('0 %')).toBeInTheDocument();
  });

  it('shows its percentage on the hub', async () => {
    syncServer.seed('goal', [repairs]);
    syncServer.seed('list', [repairSteps]);
    seedSteps(['Обои'], ['Смета'], repairSteps);

    renderApp('/goals');

    const row = await screen.findByRole('link', { name: /Ремонт/ });
    expect(await within(row).findByText('50 %')).toBeInTheDocument();
  });

  it('offers «Отметить достигнутой» once every step is Done', async () => {
    syncServer.seed('goal', [repairs]);
    syncServer.seed('list', [repairSteps]);
    seedSteps([], ['Смета'], repairSteps);
    const user = userEvent.setup();
    renderApp(`/goals/${repairs.id}`);

    await user.click(await screen.findByRole('button', { name: 'Отметить достигнутой' }));

    await waitFor(() => {
      expect(syncServer.operations('goal').map((operation) => operation.fields)).toEqual([
        // The device's day goes with it: achieved offline, it counts in the month it was.
        { status: 'ACHIEVED', achievedOn: '2026-06-10' },
      ]);
    });
  });
});

describe('Deleting a Goal', () => {
  it('says how many steps go with it: «Вместе с ней удалятся 2 задачи.»', async () => {
    syncServer.seed('goal', [marathon]);
    syncServer.seed('list', [steps]);
    seedSteps(['Записаться на забег'], ['Купить кроссовки']);
    const user = userEvent.setup();
    renderApp(`/goals/${marathon.id}`);
    await within(await stepsSection()).findByRole('checkbox', {
      name: 'Выполнено «Записаться на забег»',
    });

    await user.click(await screen.findByRole('button', { name: 'Удалить' }));

    const sheet = screen.getByRole('dialog', { name: 'Удалить «Марафон»?' });
    expect(within(sheet).getByText('Вместе с ней удалятся 2 задачи.')).toBeInTheDocument();
  });

  it('asks only the first sentence when it has no steps', async () => {
    syncServer.seed('goal', [marathon]);
    syncServer.seed('list', [steps]);
    const user = userEvent.setup();
    renderApp(`/goals/${marathon.id}`);
    expect(await screen.findByText('Задач пока нет')).toBeInTheDocument();

    await user.click(await screen.findByRole('button', { name: 'Удалить' }));

    const sheet = screen.getByRole('dialog', { name: 'Удалить «Марафон»?' });
    expect(within(sheet).queryByText(/Вместе с ней/)).not.toBeInTheDocument();
  });

  it('leaves no step for a device that first syncs after it', async () => {
    syncServer.seed('goal', [marathon]);
    syncServer.seed('list', [steps]);
    const [race] = seedSteps(['Записаться на забег']);
    if (race === undefined) throw new Error('no step');
    // Deleted on another device before this one ever synced: a first sync drops tombstones, so
    // only the server deleting the Goal list and its Items with the Goal keeps them off here.
    syncServer.change('goal', marathon.id, 'deleted');
    const chores = listRow(2, 'Дела', 'TODO', { visibility: 'PRIVATE' });
    syncServer.seed('list', [chores]);
    syncServer.seed('pin', [pinRow(1, chores.id)]);

    const app = renderApp('/');
    // The first sync is in once Home shows the pinned List it brought.
    expect(await screen.findByRole('link', { name: /Дела/ })).toBeInTheDocument();
    await app.router.navigate(`/lists/${steps.id}/items/${race.id}`);

    expect(
      await screen.findByText('Такого списка нет: возможно, его удалили.'),
    ).toBeInTheDocument();
  });

  it('takes its steps off this device before the server answers', async () => {
    syncServer.seed('goal', [marathon]);
    syncServer.seed('list', [steps]);
    const [race] = seedSteps(['Записаться на забег']);
    if (race === undefined) throw new Error('no step');
    const user = userEvent.setup();
    const app = renderApp(`/goals/${marathon.id}`);
    await within(await stepsSection()).findByRole('checkbox', {
      name: 'Выполнено «Записаться на забег»',
    });
    // The other device deleted the Goal meanwhile: the server ignores this one's rename of it, and
    // no pull has brought the tombstones yet.
    const release = syncServer.holdPulls();
    syncServer.change('goal', marathon.id, 'deleted');

    await user.type(screen.getByRole('textbox', { name: 'Название' }), '!');
    await user.tab();
    await waitFor(() => {
      expect(syncServer.operations('goal')).toHaveLength(1);
    });
    await app.router.navigate(`/lists/${steps.id}/items/${race.id}`);

    expect(
      await screen.findByText('Такого списка нет: возможно, его удалили.'),
    ).toBeInTheDocument();
    release();
  });
});

describe('The store upgrade that indexes Lists by Goal', () => {
  it('keeps a change still waiting in the store of the app version before it', async () => {
    // The store as the app before Goal lists created it (schema version 13), with a List renamed
    // offline and not sent yet.
    const chores = listRow(2, 'Дела', 'TODO', { visibility: 'PRIVATE' });
    await upgradeStoreFrom(13, async (older) => {
      await older.table('list').put({ ...chores, name: 'По дому' });
      await older
        .table('outbox')
        .add({ table: 'list', id: chores.id, op: 'upsert', fields: { name: 'По дому' } });
    });
    syncServer.seed('list', [chores, steps]);
    syncServer.seed('goal', [marathon]);
    seedSteps(['Записаться на забег']);

    renderApp(`/goals/${marathon.id}`);

    await waitFor(() => {
      expect(syncServer.row('list', chores.id)).toMatchObject({ name: 'По дому' });
    });
    expect(
      await within(await stepsSection()).findByRole('checkbox', {
        name: 'Выполнено «Записаться на забег»',
      }),
    ).toBeInTheDocument();
  });
});
