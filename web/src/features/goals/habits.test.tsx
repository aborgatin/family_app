import { screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { anna, boris, invitesHandler, membersHandler, sessionHandler } from '@/test/fixtures';
import {
  areaRatingRow,
  checkInRow,
  goalRow,
  goalsProfileRow,
  habitRow,
  lifeAreaRow,
} from '@/test/goals';
import { upgradeStoreFrom } from '@/test/olderStore';
import { renderApp } from '@/test/renderApp';
import { server } from '@/test/server';
import { syncServer } from '@/test/syncServer';

// Habits (spec #151 "Habits", ticket #160): «Привычки сегодня» on the hub, `/goals/habits` with
// each Habit's week grid and Streak, the «Новая привычка» sheet, stopping, resuming and deleting a
// Habit, and the Habits a deleted Life area leaves in «Без сферы». Today is Thursday 10 December
// 2026; the week runs from Monday 7 to Sunday 13 December.

const DECEMBER_10 = new Date(2026, 11, 10, 10, 0);

const health = lifeAreaRow(1, 'Здоровье и спорт');
const money = lifeAreaRow(3, 'Деньги');

const jogging = habitRow(1, 'Бег', { period: 'WEEK', timesPerPeriod: 2, lifeAreaId: health.id });
const water = habitRow(2, 'Вода', { createdAt: '2026-11-01T08:00:00Z' });

beforeEach(() => {
  document.cookie = 'XSRF-TOKEN=token-from-server';
  server.use(sessionHandler({ bootstrapRequired: false, member: anna }).handler);
  server.use(membersHandler([anna, boris]), invitesHandler([]));
  vi.useFakeTimers({ toFake: ['Date'], now: DECEMBER_10 });
});
afterEach(() => {
  vi.useRealTimers();
  document.cookie = 'XSRF-TOKEN=; expires=Thu, 01 Jan 1970 00:00:00 GMT';
});

function seed(
  habits: ReturnType<typeof habitRow>[],
  checkIns: ReturnType<typeof checkInRow>[] = [],
  areas: ReturnType<typeof lifeAreaRow>[] = [health],
) {
  syncServer.seed('goals_profile', [goalsProfileRow(true)]);
  syncServer.seed('life_area', areas);
  if (habits.length > 0) syncServer.seed('habit', habits);
  if (checkIns.length > 0) syncServer.seed('check_in', checkIns);
}

async function habitsPage() {
  const app = renderApp('/goals/habits');
  await screen.findByRole('heading', { level: 1, name: 'Привычки' });
  return app;
}

/** A Habit's block on `/goals/habits`: its row, its Streak and its week grid. */
async function habitBlock(name: string) {
  return screen.findByRole('region', { name });
}

/** The day checkboxes of a Habit's week grid, Monday to Sunday. */
async function weekGrid(name: string) {
  const grid = within(await habitBlock(name)).getByRole('group', { name: `Неделя «${name}»` });
  return within(grid).getAllByRole('checkbox');
}

async function todaysHabits() {
  return screen.findByRole('region', { name: 'Привычки сегодня' });
}

describe('`/goals/habits`', () => {
  it('says there are no Habits yet and offers «+ Новая привычка»', async () => {
    seed([]);
    await habitsPage();

    expect(await screen.findByText('Привычек пока нет')).toBeInTheDocument();
    expect(screen.getByRole('button', { name: '+ Новая привычка' })).toBeInTheDocument();
  });

  it('opens from «Все привычки» on the hub, back to the hub', async () => {
    seed([water]);
    const user = userEvent.setup();
    const app = renderApp('/goals');

    await user.click(within(await todaysHabits()).getByRole('link', { name: 'Все привычки' }));

    expect(app.location()).toBe('/goals/habits');
    await screen.findByRole('heading', { level: 1, name: 'Привычки' });
    await user.click(
      within(screen.getByRole('banner')).getByRole('link', { name: /Цели и сферы/ }),
    );
    expect(app.location()).toBe('/goals');
  });

  it('shows each Habit by creation with its Streak in days, weeks or months', async () => {
    const reading = habitRow(3, 'Чтение', {
      period: 'MONTH',
      timesPerPeriod: 1,
      createdOn: '2026-10-01',
      createdAt: '2026-10-01T20:00:00Z',
    });
    seed(
      [reading, jogging, water],
      [
        checkInRow(water, '2026-12-07'),
        checkInRow(water, '2026-12-08'),
        checkInRow(water, '2026-12-09'),
        checkInRow(jogging, '2026-11-24'),
        checkInRow(jogging, '2026-11-26'),
        checkInRow(jogging, '2026-12-01'),
        checkInRow(jogging, '2026-12-03'),
        checkInRow(reading, '2026-10-12'),
        checkInRow(reading, '2026-11-12'),
      ],
    );
    await habitsPage();

    await waitFor(async () => {
      expect(within(await habitBlock('Бег')).getByText('Серия: 2 недели')).toBeInTheDocument();
    });
    expect(within(await habitBlock('Вода')).getByText('Серия: 3 дня')).toBeInTheDocument();
    expect(within(await habitBlock('Чтение')).getByText('Серия: 2 месяца')).toBeInTheDocument();
    const names = screen
      .getAllByRole('region')
      .map((region) => region.getAttribute('aria-label'))
      .filter((name) => name !== null);
    expect(names).toEqual(['Чтение', 'Вода', 'Бег']);
  });

  it('shows the week Monday to Sunday, the days to come disabled', async () => {
    seed([water], [checkInRow(water, '2026-12-08')]);
    await habitsPage();

    const days = await weekGrid('Вода');

    expect(days.map((day) => day.getAttribute('aria-label'))).toEqual([
      'понедельник, 7 декабря',
      'вторник, 8 декабря',
      'среда, 9 декабря',
      'четверг, 10 декабря',
      'пятница, 11 декабря',
      'суббота, 12 декабря',
      'воскресенье, 13 декабря',
    ]);
    await waitFor(() => {
      expect(days.map((day) => day.getAttribute('aria-checked'))).toEqual([
        'false',
        'true',
        'false',
        'false',
        'false',
        'false',
        'false',
      ]);
    });
    expect(days.map((day) => (day as HTMLButtonElement).disabled)).toEqual([
      false,
      false,
      false,
      false,
      true,
      true,
      true,
    ]);
  });

  it('checks a past day in with one tap and unchecks it with a second, the same row each time', async () => {
    seed([water]);
    const user = userEvent.setup();
    await habitsPage();
    const wednesday = within(await habitBlock('Вода')).getByRole('checkbox', {
      name: 'среда, 9 декабря',
    });
    const id = checkInRow(water, '2026-12-09').id;

    await user.click(wednesday);
    await waitFor(() => {
      expect(syncServer.row('check_in', id)).toMatchObject({
        habitId: water.id,
        day: '2026-12-09',
      });
    });
    expect(within(await habitBlock('Вода')).getByText('Серия: 1 день')).toBeInTheDocument();

    await user.click(wednesday);
    await waitFor(() => {
      expect(syncServer.row('check_in', id)).toBeUndefined();
    });

    await user.click(wednesday);
    await waitFor(() => {
      expect(syncServer.row('check_in', id)).toMatchObject({ day: '2026-12-09' });
    });
    expect(syncServer.operations('check_in').map(({ id: pushed, op }) => [pushed, op])).toEqual([
      [id, 'upsert'],
      [id, 'delete'],
      [id, 'upsert'],
    ]);
  });

  it('stops a Habit into a collapsed «Остановленные» and resumes it', async () => {
    seed([water]);
    const user = userEvent.setup();
    await habitsPage();

    await user.click(within(await habitBlock('Вода')).getByRole('button', { name: /^Вода/ }));
    await user.click(
      within(screen.getByRole('dialog', { name: 'Вода' })).getByRole('button', {
        name: 'Остановить',
      }),
    );

    await waitFor(() => {
      expect(syncServer.row('habit', water.id)).toMatchObject({
        stopped: true,
        stoppedPeriods: [{ from: '2026-12-10', to: null }],
      });
    });
    expect(screen.queryByRole('region', { name: 'Вода' })).not.toBeInTheDocument();
    const stopped = screen.getByRole('region', { name: 'Остановленные' });
    expect(within(stopped).queryByRole('button', { name: /^Вода/ })).not.toBeInTheDocument();
    await user.click(within(stopped).getByRole('button', { name: 'Показать' }));

    await user.click(within(stopped).getByRole('button', { name: /^Вода/ }));
    await user.click(
      within(screen.getByRole('dialog', { name: 'Вода' })).getByRole('button', {
        name: 'Возобновить',
      }),
    );

    await waitFor(() => {
      expect(syncServer.row('habit', water.id)).toMatchObject({
        stopped: false,
        stoppedPeriods: [{ from: '2026-12-10', to: '2026-12-10' }],
      });
    });
    expect(await habitBlock('Вода')).toBeInTheDocument();
    expect(screen.queryByRole('region', { name: 'Остановленные' })).not.toBeInTheDocument();
  });

  it('deletes a Habit after «Удалить «Вода»? Отметки удалятся.»', async () => {
    seed([water], [checkInRow(water, '2026-12-08')]);
    const user = userEvent.setup();
    await habitsPage();

    await user.click(within(await habitBlock('Вода')).getByRole('button', { name: /^Вода/ }));
    await user.click(
      within(screen.getByRole('dialog', { name: 'Вода' })).getByRole('button', {
        name: 'Удалить',
      }),
    );
    const confirm = screen.getByRole('dialog', { name: 'Удалить «Вода»?' });
    expect(within(confirm).getByText('Отметки удалятся.')).toBeInTheDocument();
    await user.click(within(confirm).getByRole('button', { name: 'Удалить' }));

    await waitFor(() => {
      expect(syncServer.row('habit', water.id)).toBeUndefined();
    });
    expect(syncServer.row('check_in', checkInRow(water, '2026-12-08').id)).toBeUndefined();
    expect(await screen.findByText('Привычек пока нет')).toBeInTheDocument();
  });
});

describe('«Новая привычка»', () => {
  it('adds a Habit with «Название», «Сфера» and «Как часто», created today', async () => {
    seed([]);
    const user = userEvent.setup();
    await habitsPage();

    await user.click(await screen.findByRole('button', { name: '+ Новая привычка' }));
    const sheet = screen.getByRole('dialog', { name: 'Новая привычка' });
    await user.type(within(sheet).getByRole('textbox', { name: 'Название' }), ' Бег ');
    // The Life areas load after the sheet opens.
    await within(sheet).findByRole('option', { name: 'Здоровье и спорт' });
    await user.selectOptions(
      within(sheet).getByRole('combobox', { name: 'Сфера' }),
      'Здоровье и спорт',
    );
    await user.click(within(sheet).getByRole('radio', { name: 'В неделю' }));
    await user.selectOptions(
      within(sheet).getByRole('combobox', { name: 'Сколько раз' }),
      '3 раза в неделю',
    );
    await user.click(within(sheet).getByRole('button', { name: 'Готово' }));

    expect(await habitBlock('Бег')).toBeInTheDocument();
    await waitFor(() => {
      expect(syncServer.rows('habit')).toEqual([
        expect.objectContaining({
          name: 'Бег',
          lifeAreaId: health.id,
          period: 'WEEK',
          timesPerPeriod: 3,
          createdOn: '2026-12-10',
        }),
      ]);
    });
  });

  it('adds a daily Habit in no Life area by default, and needs a name', async () => {
    seed([]);
    const user = userEvent.setup();
    await habitsPage();

    await user.click(await screen.findByRole('button', { name: '+ Новая привычка' }));
    const sheet = screen.getByRole('dialog', { name: 'Новая привычка' });
    expect(within(sheet).queryByRole('combobox', { name: 'Сколько раз' })).not.toBeInTheDocument();
    await user.click(within(sheet).getByRole('button', { name: 'Готово' }));
    expect(within(sheet).getByText('Заполните это поле')).toBeInTheDocument();

    await user.type(within(sheet).getByRole('textbox', { name: 'Название' }), 'Вода');
    await user.click(within(sheet).getByRole('button', { name: 'Готово' }));

    await waitFor(() => {
      expect(syncServer.rows('habit')).toEqual([
        expect.objectContaining({ name: 'Вода', period: 'DAY', timesPerPeriod: 1 }),
      ]);
    });
    expect(syncServer.rows('habit')[0]).not.toHaveProperty('lifeAreaId');
  });
});

describe('«Привычки сегодня» on the hub', () => {
  it('has a toggle per active Habit, the period’s count for weekly and monthly ones, and «Все привычки»', async () => {
    const reading = habitRow(3, 'Чтение', { period: 'MONTH', timesPerPeriod: 8 });
    const stoppedOne = habitRow(4, 'Медитация', { stopped: true });
    seed(
      [water, jogging, reading, stoppedOne],
      [
        checkInRow(water, '2026-12-10'),
        checkInRow(jogging, '2026-12-08'),
        checkInRow(reading, '2026-12-01'),
        checkInRow(reading, '2026-12-02'),
        checkInRow(reading, '2026-12-03'),
      ],
    );
    renderApp('/goals');
    const section = await todaysHabits();

    await waitFor(() => {
      expect(within(section).getByRole('checkbox', { name: 'Сегодня «Вода»' })).toBeChecked();
    });
    expect(within(section).getByRole('checkbox', { name: 'Сегодня «Бег»' })).not.toBeChecked();
    expect(within(section).getByText('1 из 2 на этой неделе')).toBeInTheDocument();
    expect(within(section).getByText('3 из 8 в этом месяце')).toBeInTheDocument();
    expect(
      within(section).queryByRole('checkbox', { name: 'Сегодня «Медитация»' }),
    ).not.toBeInTheDocument();
    expect(within(section).getByRole('link', { name: 'Все привычки' })).toBeInTheDocument();
  });

  it('checks in today with a tap and removes it with a second, without asking', async () => {
    seed([jogging], [checkInRow(jogging, '2026-12-08')]);
    const user = userEvent.setup();
    renderApp('/goals');
    const section = await todaysHabits();
    const toggle = await within(section).findByRole('checkbox', { name: 'Сегодня «Бег»' });
    const id = checkInRow(jogging, '2026-12-10').id;

    await user.click(toggle);
    await waitFor(() => {
      expect(syncServer.row('check_in', id)).toMatchObject({
        habitId: jogging.id,
        day: '2026-12-10',
      });
    });
    expect(within(section).getByText('2 из 2 на этой неделе')).toBeInTheDocument();

    await user.click(toggle);
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument();
    await waitFor(() => {
      expect(syncServer.row('check_in', id)).toBeUndefined();
    });
    expect(within(section).getByText('1 из 2 на этой неделе')).toBeInTheDocument();
  });

  it('says there are no Habits yet', async () => {
    seed([]);
    renderApp('/goals');

    expect(await within(await todaysHabits()).findByText('Привычек пока нет')).toBeInTheDocument();
  });
});

describe('Deleting a Life area with Habits', () => {
  async function confirmDeleting(name: string) {
    const user = userEvent.setup();
    renderApp('/goals/areas');
    const section = await screen.findByRole('region', { name: 'Сферы' });
    await within(section).findByRole('list', { name: 'Сферы' });
    await user.click(within(section).getByRole('button', { name: 'Изменить' }));
    await user.click(within(section).getByRole('button', { name: `Удалить «${name}»` }));
    return { user, sheet: screen.getByRole('dialog', { name: `Удалить «${name}»?` }) };
  }

  it('says its Goals and Habits go to «Без сферы», after the ratings it deletes', async () => {
    seed([habitRow(1, 'Копилка', { lifeAreaId: money.id })], [], [health, money]);
    syncServer.seed('goal', [
      goalRow(1, 'Копить', 2026, { lifeAreaId: money.id }),
      goalRow(2, 'Инвестировать', 2026, { lifeAreaId: money.id }),
    ]);
    syncServer.seed('area_rating', [areaRatingRow(money, '2026-12', 5)]);

    const { sheet } = await confirmDeleting('Деньги');

    expect(
      within(sheet).getByText(
        '1 оценка будет удалена, 2 цели и 1 привычка перейдут в «Без сферы».',
      ),
    ).toBeInTheDocument();
  });

  it('says only the Habits when it has nothing else', async () => {
    seed(
      [
        habitRow(1, 'Копилка', { lifeAreaId: money.id }),
        habitRow(2, 'Бюджет', { lifeAreaId: money.id, stopped: true }),
      ],
      [],
      [health, money],
    );

    const { sheet } = await confirmDeleting('Деньги');

    expect(within(sheet).getByText('2 привычки перейдут в «Без сферы».')).toBeInTheDocument();
  });

  it('moves its Habits to no Life area', async () => {
    const saving = habitRow(1, 'Копилка', { lifeAreaId: money.id });
    seed([saving], [], [health, money]);

    const { user, sheet } = await confirmDeleting('Деньги');
    await user.click(within(sheet).getByRole('button', { name: 'Удалить' }));

    await waitFor(() => {
      expect(syncServer.row('habit', saving.id)).toMatchObject({ lifeAreaId: null });
    });
  });
});

describe('The store upgrade that adds Habits and Check-ins', () => {
  it('keeps a change still waiting in the store of the app version before it', async () => {
    // The store as the app before Habits created it (schema version 14), with a Life area renamed
    // offline and not sent yet.
    await upgradeStoreFrom(14, async (older) => {
      await older.table('goals_profile').put(goalsProfileRow(true));
      await older.table('life_area').put({ ...health, name: 'Спорт' });
      await older
        .table('outbox')
        .add({ table: 'life_area', id: health.id, op: 'upsert', fields: { name: 'Спорт' } });
    });
    seed([water], [checkInRow(water, '2026-12-09')]);

    renderApp('/goals/habits');

    await waitFor(() => {
      expect(syncServer.row('life_area', health.id)).toMatchObject({ name: 'Спорт' });
    });
    // The upgraded store has the new tables: the pull brings the Habit and its Check-in.
    expect(await within(await habitBlock('Вода')).findByText('Серия: 1 день')).toBeInTheDocument();
  });
});
