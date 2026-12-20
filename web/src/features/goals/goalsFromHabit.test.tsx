import { screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { dayOf, localDay } from '@/shared/dates';
import { anna, boris, invitesHandler, membersHandler, sessionHandler } from '@/test/fixtures';
import {
  checkInRow,
  goalListRow,
  goalRow,
  goalsProfileRow,
  habitGoalRow,
  habitRow,
  lifeAreaRow,
} from '@/test/goals';
import { renderApp } from '@/test/renderApp';
import { server } from '@/test/server';
import { syncServer } from '@/test/syncServer';

// Goals counted from a Habit (spec #151, ticket #161): «34 из 100 отметок · Бег» on the Goal page
// and the hub, «По привычке» in «Новая цель», the Habit delete ActionSheet naming the Goals that
// count it, and carrying such a Goal over. Today is 10 June 2026.

const JUNE_10 = new Date(2026, 5, 10, 10, 0);

const health = lifeAreaRow(1, 'Здоровье и спорт');
const jogging = habitRow(1, 'Бег');
const water = habitRow(2, 'Вода', { createdAt: '2026-11-01T08:00:00Z' });

/** `count` Check-ins of `habit`, one a day from `first` (`YYYY-MM-DD`) on. */
function checkInsFrom(habit: { id: string }, first: string, count: number) {
  const start = localDay(first);
  return Array.from({ length: count }, (_, index) =>
    checkInRow(
      habit,
      dayOf(new Date(start.getFullYear(), start.getMonth(), start.getDate() + index)),
    ),
  );
}

beforeEach(() => {
  document.cookie = 'XSRF-TOKEN=token-from-server';
  server.use(sessionHandler({ bootstrapRequired: false, member: anna }).handler);
  server.use(membersHandler([anna, boris]), invitesHandler([]));
  vi.useFakeTimers({ toFake: ['Date'], now: JUNE_10 });
});
afterEach(() => {
  vi.useRealTimers();
  document.cookie = 'XSRF-TOKEN=; expires=Thu, 01 Jan 1970 00:00:00 GMT';
});

function seed(
  goals: ReturnType<typeof goalRow>[],
  habits: ReturnType<typeof habitRow>[] = [jogging],
  checkIns: ReturnType<typeof checkInRow>[] = [],
) {
  syncServer.seed('goals_profile', [goalsProfileRow(true)]);
  syncServer.seed('life_area', [health]);
  if (goals.length > 0) syncServer.seed('goal', goals);
  syncServer.seed('habit', habits);
  if (checkIns.length > 0) syncServer.seed('check_in', checkIns);
}

describe('A Goal counted from a Habit', () => {
  it('is carried over to next year counting the same Habit, towards the same target', async () => {
    vi.setSystemTime(new Date(2026, 10, 1, 10, 0));
    const run = habitGoalRow(1, 'Бег', 2026, jogging, 100, { lifeAreaId: health.id });
    seed([run]);
    syncServer.seed('list', [goalListRow(1, run)]);
    const user = userEvent.setup();
    renderApp(`/goals/${run.id}`);

    await user.click(await screen.findByRole('button', { name: 'Перенести в 2027' }));

    await waitFor(() => {
      expect(syncServer.operations('goal').map((operation) => operation.fields)).toEqual([
        {
          year: 2027,
          name: 'Бег',
          lifeAreaId: health.id,
          status: 'ACTIVE',
          progressKind: 'FROM_HABIT',
          habitId: jogging.id,
          target: 100,
        },
      ]);
    });
  });

  it('shows «34 из 100 отметок · Бег»: the Habit’s Check-ins in the Goal’s year', async () => {
    const run = habitGoalRow(1, 'Полумарафон', 2026, jogging, 100);
    seed(
      [run],
      [jogging],
      [...checkInsFrom(jogging, '2025-12-30', 2), ...checkInsFrom(jogging, '2026-01-01', 34)],
    );

    renderApp(`/goals/${run.id}`);

    const progress = await screen.findByRole('region', { name: 'Прогресс' });
    expect(await within(progress).findByText('34 из 100 отметок · Бег')).toBeInTheDocument();
    expect(within(progress).getByText('34 %')).toBeInTheDocument();
    expect(within(progress).getByRole('progressbar', { name: 'Полумарафон' })).toHaveAttribute(
      'aria-valuenow',
      '34',
    );
    expect(within(progress).queryByRole('textbox')).not.toBeInTheDocument();
  });

  it('shows its percentage on the hub', async () => {
    seed(
      [habitGoalRow(1, 'Полумарафон', 2026, jogging, 100)],
      [jogging],
      checkInsFrom(jogging, '2026-01-01', 34),
    );

    renderApp('/goals');

    const goal = await within(await screen.findByRole('region', { name: 'Цели 2026' })).findByRole(
      'link',
      { name: /Полумарафон/ },
    );
    expect(await within(goal).findByText('34 %')).toBeInTheDocument();
  });
});

describe('«Новая цель» «По привычке»', () => {
  async function openSheet() {
    const user = userEvent.setup();
    renderApp('/goals');
    await user.click(
      await within(await screen.findByRole('region', { name: 'Цели 2026' })).findByRole('button', {
        name: '+ Новая цель',
      }),
    );
    const sheet = await screen.findByRole('dialog', { name: 'Новая цель' });
    await user.type(within(sheet).getByRole('textbox', { name: 'Название' }), 'Полумарафон');
    await user.selectOptions(
      within(sheet).getByRole('combobox', { name: 'Как считать' }),
      'По привычке',
    );
    return { user, sheet };
  }

  it('saves a Goal counting the chosen Habit’s Check-ins, «Сколько отметок» of them', async () => {
    seed([], [jogging, water]);
    const { user, sheet } = await openSheet();

    expect(within(sheet).queryByRole('textbox', { name: 'Старт' })).not.toBeInTheDocument();
    await user.selectOptions(within(sheet).getByRole('combobox', { name: 'Привычка' }), 'Вода');
    await user.type(within(sheet).getByRole('textbox', { name: 'Сколько отметок' }), '100');
    await user.click(within(sheet).getByRole('button', { name: 'Готово' }));

    await waitFor(() => {
      expect(syncServer.operations('goal').map((operation) => operation.fields)).toEqual([
        {
          year: 2026,
          name: 'Полумарафон',
          status: 'ACTIVE',
          progressKind: 'FROM_HABIT',
          habitId: water.id,
          target: 100,
        },
      ]);
    });
  });

  it('says «Выберите привычку» and needs a whole number of Check-ins, saving nothing', async () => {
    seed([], [jogging]);
    const { user, sheet } = await openSheet();

    expect(within(sheet).getByRole('combobox', { name: 'Привычка' })).toHaveDisplayValue(
      'Не выбрана',
    );
    await user.type(within(sheet).getByRole('textbox', { name: 'Сколько отметок' }), '2,5');
    await user.click(within(sheet).getByRole('button', { name: 'Готово' }));

    expect(await within(sheet).findByText('Выберите привычку')).toBeInTheDocument();
    expect(within(sheet).getByText(/Недопустимое значение/)).toBeInTheDocument();
    expect(syncServer.operations('goal')).toEqual([]);
  });
});

describe('Deleting a Habit that Goals count', () => {
  /** Opens «Удалить «Бег»?» from the Habit's actions on `/goals/habits`. */
  async function askToDelete(name: string) {
    const user = userEvent.setup();
    renderApp('/goals/habits');
    await user.click(
      within(await screen.findByRole('region', { name })).getByRole('button', {
        name: new RegExp(`^${name}`),
      }),
    );
    await user.click(
      within(screen.getByRole('dialog', { name })).getByRole('button', { name: 'Удалить' }),
    );
    return { user, confirm: screen.getByRole('dialog', { name: `Удалить «${name}»?` }) };
  }

  function buttonsOf(dialog: HTMLElement) {
    return within(dialog)
      .getAllByRole('button')
      .map((button) => button.textContent);
  }

  it('says only that its Check-ins go when no Goal counts it', async () => {
    seed([habitGoalRow(1, 'Вода 2026', 2026, water, 300)], [jogging, water]);

    const { confirm } = await askToDelete('Бег');

    expect(within(confirm).getByText('Отметки удалятся.')).toBeInTheDocument();
    expect(buttonsOf(confirm)).toEqual(['Удалить', 'Остановить', 'Отменить']);
  });

  it('offers no «Остановить» for a stopped Habit', async () => {
    seed(
      [],
      [habitRow(1, 'Бег', { stopped: true, stoppedPeriods: [{ from: '2026-06-01', to: null }] })],
    );
    const user = userEvent.setup();
    renderApp('/goals/habits');
    const stopped = await screen.findByRole('region', { name: 'Остановленные' });
    await user.click(within(stopped).getByRole('button', { name: 'Показать' }));
    await user.click(within(stopped).getByRole('button', { name: /^Бег/ }));
    await user.click(
      within(screen.getByRole('dialog', { name: 'Бег' })).getByRole('button', { name: 'Удалить' }),
    );

    const confirm = screen.getByRole('dialog', { name: 'Удалить «Бег»?' });
    expect(buttonsOf(confirm)).toEqual(['Удалить', 'Отменить']);
  });

  it('says the one Goal counting it keeps its Check-ins and is counted by hand from now on', async () => {
    seed(
      [habitGoalRow(1, 'Полумарафон', 2026, jogging, 100)],
      [jogging],
      [...checkInsFrom(jogging, '2025-12-31', 1), ...checkInsFrom(jogging, '2026-01-01', 34)],
    );

    const { confirm } = await askToDelete('Бег');

    expect(
      within(confirm).getByText(
        'Отметки удалятся. Цель «Полумарафон» сохранит 34 отметки и дальше будет считаться вручную.',
      ),
    ).toBeInTheDocument();
  });

  it('names every Goal counting it, of every year', async () => {
    seed([
      habitGoalRow(1, 'Полумарафон', 2026, jogging, 100),
      habitGoalRow(2, 'Бег 2027', 2027, jogging, 150),
      goalRow(3, 'Вес', 2026),
    ]);

    const { confirm } = await askToDelete('Бег');

    expect(
      within(confirm).getByText(
        'Отметки удалятся. Цели «Полумарафон», «Бег 2027» сохранят набранное и дальше будут считаться вручную.',
      ),
    ).toBeInTheDocument();
  });

  it('turns the Goal counting it into a Number Goal at the Check-ins it had', async () => {
    const run = habitGoalRow(1, 'Полумарафон', 2026, jogging, 100);
    seed([run], [jogging], checkInsFrom(jogging, '2026-01-01', 34));

    const { user, confirm } = await askToDelete('Бег');
    await user.click(within(confirm).getByRole('button', { name: 'Удалить' }));
    await waitFor(() => {
      expect(syncServer.row('habit', jogging.id)).toBeUndefined();
    });
    await user.click(screen.getByRole('link', { name: 'Цели и сферы' }));
    await user.click(await screen.findByRole('link', { name: /Полумарафон/ }));

    // Counted from the pulled copy of the Goal, which the server turned into a Number Goal; the
    // device names its unit in the same push, after the Habit's delete.
    expect(await screen.findByRole('textbox', { name: 'Текущее значение' })).toHaveValue('34');
    const progress = screen.getByRole('region', { name: 'Прогресс' });
    expect(within(progress).getByText('34 из 100 отметок')).toBeInTheDocument();
    const push = syncServer.pushes.find(({ operations }) =>
      operations.some(({ table }) => table === 'habit'),
    );
    expect(push?.operations.map(({ table, op, fields }) => ({ table, op, fields }))).toEqual([
      { table: 'habit', op: 'delete', fields: undefined },
      { table: 'goal', op: 'upsert', fields: { unit: 'отметок' } },
    ]);
  });

  it('stops it instead with «Остановить»', async () => {
    seed([habitGoalRow(1, 'Полумарафон', 2026, jogging, 100)]);

    const { user, confirm } = await askToDelete('Бег');
    await user.click(within(confirm).getByRole('button', { name: 'Остановить' }));

    await waitFor(() => {
      expect(syncServer.row('habit', jogging.id)).toMatchObject({
        stopped: true,
        stoppedPeriods: [{ from: '2026-06-10', to: null }],
      });
    });
    expect(syncServer.row('habit', jogging.id)).toBeDefined();
  });
});
