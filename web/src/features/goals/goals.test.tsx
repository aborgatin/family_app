import { screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { anna, boris, invitesHandler, membersHandler, sessionHandler } from '@/test/fixtures';
import { areaRatingRow, goalRow, goalsProfileRow, lifeAreaRow, numberGoalRow } from '@/test/goals';
import { upgradeStoreFrom } from '@/test/olderStore';
import { renderApp } from '@/test/renderApp';
import { server } from '@/test/server';
import { syncServer } from '@/test/syncServer';

// Goals (spec #151, ticket #157): «Цели <год>» on the hub, the «Новая цель» sheet, the Goal page
// `/goals/:goalId` with a Number or None, and the Goals a deleted Life area leaves in «Без сферы».

const DECEMBER_20 = new Date(2026, 11, 20, 10, 0);
const JUNE_10 = new Date(2026, 5, 10, 10, 0);
const NOVEMBER_10 = new Date(2026, 10, 10, 10, 0);

const health = lifeAreaRow(1, 'Здоровье и спорт');
const work = lifeAreaRow(2, 'Работа');
const money = lifeAreaRow(3, 'Деньги');

beforeEach(() => {
  document.cookie = 'XSRF-TOKEN=token-from-server';
  server.use(sessionHandler({ bootstrapRequired: false, member: anna }).handler);
  server.use(membersHandler([anna, boris]), invitesHandler([]));
});
afterEach(() => {
  vi.useRealTimers();
  document.cookie = 'XSRF-TOKEN=; expires=Thu, 01 Jan 1970 00:00:00 GMT';
});

function today(now: Date) {
  vi.useFakeTimers({ toFake: ['Date'], now });
}

function seed(
  areas: ReturnType<typeof lifeAreaRow>[],
  goals: ReturnType<typeof goalRow>[] = [],
  ratings: ReturnType<typeof areaRatingRow>[] = [],
) {
  syncServer.seed('goals_profile', [goalsProfileRow(true)]);
  syncServer.seed('life_area', areas);
  if (goals.length > 0) syncServer.seed('goal', goals);
  if (ratings.length > 0) syncServer.seed('area_rating', ratings);
}

/** The hub's Goals of the year it shows: «Цели 2026». */
async function goalsOfYear(year: number) {
  return screen.findByRole('region', { name: `Цели ${String(year)}` });
}

/**
 * The Life area sections in the hub's year, each with its Goals' rows: the text of each, which
 * starts with the Goal's name.
 */
function sectionsIn(region: HTMLElement) {
  return within(region)
    .queryAllByRole('region')
    .map((section) => ({
      area: within(section).getAllByRole('heading')[0]?.textContent,
      goals: within(section)
        .queryAllByRole('link')
        .map((link) => link.textContent),
    }));
}

/** Rows whose text starts with these names, in this order. */
function rows(...names: string[]) {
  return names.map((name) => expect.stringMatching(new RegExp(`^${name}`)) as unknown);
}

describe('The hub «Цели <год>»', () => {
  it('groups the year’s Goals by Life area, in their order, «Без сферы» last', async () => {
    today(JUNE_10);
    seed(
      [health, work, money],
      [
        goalRow(1, 'Отпуск', 2026),
        goalRow(2, 'Повышение', 2026, { lifeAreaId: work.id }),
        goalRow(3, 'Бег', 2026, { lifeAreaId: health.id }),
        goalRow(4, 'Через год', 2027, { lifeAreaId: money.id }),
      ],
    );

    renderApp('/goals');
    const region = await goalsOfYear(2026);

    await waitFor(() => {
      expect(sectionsIn(region)).toEqual([
        { area: 'Здоровье и спорт', goals: rows('Бег') },
        { area: 'Работа', goals: rows('Повышение') },
        { area: 'Без сферы', goals: rows('Отпуск') },
      ]);
    });
  });

  it('shows a Goal whose Life area is gone here in «Без сферы»', async () => {
    today(JUNE_10);
    // Its Life area deleted on this device, before the server's copy of the Goal arrives.
    seed([health], [goalRow(1, 'Копить', 2026, { lifeAreaId: money.id })]);

    renderApp('/goals');
    const region = await goalsOfYear(2026);

    await waitFor(() => {
      expect(sectionsIn(region)).toEqual([{ area: 'Без сферы', goals: rows('Копить') }]);
    });
  });

  it('lists active, paused, achieved, then dropped Goals, each by creation', async () => {
    today(JUNE_10);
    seed(
      [health],
      [
        goalRow(1, 'Отменённая', 2026, { lifeAreaId: health.id, status: 'DROPPED' }),
        goalRow(2, 'Достигнутая', 2026, {
          lifeAreaId: health.id,
          status: 'ACHIEVED',
          achievedOn: '2026-05-01',
        }),
        goalRow(3, 'Вторая', 2026, { lifeAreaId: health.id }),
        goalRow(4, 'На паузе', 2026, { lifeAreaId: health.id, status: 'PAUSED' }),
        goalRow(5, 'Первая', 2026, { lifeAreaId: health.id, createdAt: '2025-12-31T10:00:00Z' }),
      ],
    );

    renderApp('/goals');
    const region = await goalsOfYear(2026);

    await waitFor(() => {
      expect(sectionsIn(region)).toEqual([
        {
          area: 'Здоровье и спорт',
          goals: rows('Первая', 'Вторая', 'На паузе', 'Достигнутая', 'Отменённая'),
        },
      ]);
    });
  });

  it('shows a Number Goal’s progress and a None Goal’s status', async () => {
    today(JUNE_10);
    seed(
      [health],
      [
        numberGoalRow(1, 'Бег', 2026, { start: 0, target: 80, current: 34, unit: 'км' }),
        goalRow(2, 'Читать', 2026, { status: 'PAUSED' }),
      ],
    );

    renderApp('/goals');
    const region = await goalsOfYear(2026);

    const run = await within(region).findByRole('link', { name: /Бег/ });
    expect(within(run).getByText('42 %')).toBeInTheDocument();
    expect(within(run).getByRole('progressbar', { name: 'Бег' })).toHaveAttribute(
      'aria-valuenow',
      '42.5',
    );
    const read = within(region).getByRole('link', { name: /Читать/ });
    expect(within(read).getByText('На паузе')).toBeInTheDocument();
  });

  it('shows next year in December once it has Goals', async () => {
    today(DECEMBER_20);
    seed([health], [goalRow(1, 'Этот год', 2026), goalRow(2, 'Следующий', 2027)]);

    renderApp('/goals');

    const region = await goalsOfYear(2027);
    await within(region).findByRole('link', { name: /Следующий/ });
    expect(within(region).queryByRole('link', { name: /Этот год/ })).not.toBeInTheDocument();
  });

  it('says there are no Goals yet, with «+ Новая цель»', async () => {
    today(JUNE_10);
    seed([health]);

    renderApp('/goals');
    const region = await goalsOfYear(2026);

    expect(await within(region).findByText('Целей пока нет')).toBeInTheDocument();
    expect(within(region).getByRole('button', { name: '+ Новая цель' })).toBeInTheDocument();
  });

  it('opens a Goal’s page', async () => {
    today(JUNE_10);
    const run = goalRow(1, 'Бег', 2026);
    seed([health], [run]);
    const user = userEvent.setup();
    const app = renderApp('/goals');

    await user.click(await within(await goalsOfYear(2026)).findByRole('link', { name: /Бег/ }));

    expect(app.location()).toBe(`/goals/${run.id}`);
  });
});

describe('«Новая цель»', () => {
  async function openSheet() {
    const user = userEvent.setup();
    renderApp('/goals');
    await user.click(
      await within(await goalsOfYear(2026)).findByRole('button', { name: '+ Новая цель' }),
    );
    return { user, sheet: await screen.findByRole('dialog', { name: 'Новая цель' }) };
  }

  it('saves a Number Goal with a decimal comma, its current value at the start', async () => {
    today(NOVEMBER_10);
    seed([health, work]);
    const { user, sheet } = await openSheet();

    // From November «Год» offers this year and next, this year chosen.
    const years = within(sheet).getByRole('radiogroup', { name: 'Год' });
    expect(
      within(years)
        .getAllByRole('radio')
        .map((radio) => radio.getAttribute('value')),
    ).toEqual(['2026', '2027']);
    expect(within(years).getByRole('radio', { name: '2026' })).toBeChecked();

    await user.type(within(sheet).getByRole('textbox', { name: 'Название' }), ' Вес ');
    await user.type(within(sheet).getByRole('textbox', { name: 'Зачем' }), 'Здоровье');
    await user.selectOptions(within(sheet).getByRole('combobox', { name: 'Сфера' }), 'Работа');
    await user.click(within(sheet).getByRole('radio', { name: '2027' }));
    await user.selectOptions(within(sheet).getByRole('combobox', { name: 'Как считать' }), 'Число');
    await user.type(within(sheet).getByRole('textbox', { name: 'Старт' }), '85,5');
    await user.type(within(sheet).getByRole('textbox', { name: 'Цель' }), '80');
    await user.type(within(sheet).getByRole('textbox', { name: 'Единица' }), 'кг');
    await user.click(within(sheet).getByRole('button', { name: 'Готово' }));

    await waitFor(() => {
      expect(syncServer.operations('goal')).toEqual([
        {
          table: 'goal',
          id: expect.any(String) as string,
          op: 'upsert',
          fields: {
            year: 2027,
            name: 'Вес',
            why: 'Здоровье',
            lifeAreaId: work.id,
            status: 'ACTIVE',
            progressKind: 'NUMBER',
            start: 85.5,
            target: 80,
            current: 85.5,
            unit: 'кг',
          },
        },
      ]);
    });
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument();
  });

  it('saves a Goal without progress, this year and in no Life area by default, with no «Год» before November', async () => {
    today(JUNE_10);
    seed([health]);
    const { user, sheet } = await openSheet();

    expect(within(sheet).getByRole('combobox', { name: 'Сфера' })).toHaveDisplayValue('Без сферы');
    expect(within(sheet).queryByRole('radiogroup', { name: 'Год' })).not.toBeInTheDocument();
    expect(within(sheet).queryByRole('radio')).not.toBeInTheDocument();
    await user.type(within(sheet).getByRole('textbox', { name: 'Название' }), 'Читать');
    await user.selectOptions(
      within(sheet).getByRole('combobox', { name: 'Как считать' }),
      'Без прогресса',
    );
    expect(within(sheet).queryByRole('textbox', { name: 'Старт' })).not.toBeInTheDocument();
    await user.click(within(sheet).getByRole('button', { name: 'Готово' }));

    await waitFor(() => {
      expect(syncServer.operations('goal').map((operation) => operation.fields)).toEqual([
        { year: 2026, name: 'Читать', status: 'ACTIVE', progressKind: 'NONE' },
      ]);
    });
    expect(
      await within(await goalsOfYear(2026)).findByRole('link', { name: /Читать/ }),
    ).toBeInTheDocument();
  });

  it('says «Цель должна отличаться от старта» and saves nothing', async () => {
    today(JUNE_10);
    seed([health]);
    const { user, sheet } = await openSheet();

    await user.type(within(sheet).getByRole('textbox', { name: 'Название' }), 'Вес');
    await user.type(within(sheet).getByRole('textbox', { name: 'Старт' }), '80');
    await user.type(within(sheet).getByRole('textbox', { name: 'Цель' }), '80,0');
    await user.click(within(sheet).getByRole('button', { name: 'Готово' }));

    expect(within(sheet).getByText('Цель должна отличаться от старта')).toBeInTheDocument();
    expect(within(sheet).getByRole('textbox', { name: 'Цель' })).toHaveAttribute(
      'aria-invalid',
      'true',
    );
    expect(syncServer.operations('goal')).toEqual([]);
  });

  it('needs a name, a start and a target that are numbers', async () => {
    today(JUNE_10);
    seed([health]);
    const { user, sheet } = await openSheet();

    await user.type(within(sheet).getByRole('textbox', { name: 'Старт' }), 'пять');
    await user.click(within(sheet).getByRole('button', { name: 'Готово' }));

    expect(within(sheet).getByRole('textbox', { name: 'Название' })).toHaveAttribute(
      'aria-invalid',
      'true',
    );
    expect(within(sheet).getByRole('textbox', { name: 'Старт' })).toHaveAttribute(
      'aria-invalid',
      'true',
    );
    expect(within(sheet).getByRole('textbox', { name: 'Цель' })).toHaveAttribute(
      'aria-invalid',
      'true',
    );
    expect(syncServer.operations('goal')).toEqual([]);
  });
});

describe('The Goal page', () => {
  it('shows a Number Goal «34 из 80 км» with its percentage and the year bar', async () => {
    today(JUNE_10);
    const run = numberGoalRow(
      1,
      'Бег',
      2026,
      { start: 0, target: 80, current: 34, unit: 'км' },
      { why: 'Чтобы бегать с сыном', lifeAreaId: health.id },
    );
    seed([health], [run]);

    renderApp(`/goals/${run.id}`);

    expect(await screen.findByRole('heading', { level: 1, name: 'Бег' })).toBeInTheDocument();
    expect(screen.getByRole('textbox', { name: 'Зачем' })).toHaveValue('Чтобы бегать с сыном');
    expect(await screen.findByRole('combobox', { name: 'Сфера' })).toHaveDisplayValue(
      'Здоровье и спорт',
    );
    expect(screen.getByRole('combobox', { name: 'Статус' })).toHaveDisplayValue('В работе');
    const progress = screen.getByRole('region', { name: 'Прогресс' });
    expect(within(progress).getByText('34 из 80 км')).toBeInTheDocument();
    expect(within(progress).getByText('42 %')).toBeInTheDocument();
    const bar = within(progress).getByRole('progressbar', { name: 'Бег' });
    expect(bar).toHaveAttribute('aria-valuenow', '42.5');
    // June 10th is the 161st day of 365.
    expect(bar).toHaveAttribute('aria-valuetext', '42 %, прошло 44 % года');
    expect(within(progress).getByRole('textbox', { name: 'Текущее значение' })).toHaveValue('34');
    expect(
      within(progress).queryByRole('button', { name: 'Отметить достигнутой' }),
    ).not.toBeInTheDocument();
  });

  it('shows a downward Number Goal «85,5 → 80 кг»', async () => {
    today(JUNE_10);
    const weight = numberGoalRow(1, 'Вес', 2026, {
      start: 90,
      target: 80,
      current: 85.5,
      unit: 'кг',
    });
    seed([health], [weight]);

    renderApp(`/goals/${weight.id}`);

    const progress = await screen.findByRole('region', { name: 'Прогресс' });
    expect(within(progress).getByText('85,5 → 80 кг')).toBeInTheDocument();
    expect(within(progress).getByText('45 %')).toBeInTheDocument();
    expect(within(progress).getByRole('textbox', { name: 'Текущее значение' })).toHaveValue('85,5');
  });

  it('shows a None Goal with the year bar alone', async () => {
    today(JUNE_10);
    const read = goalRow(1, 'Читать', 2026);
    seed([health], [read]);

    renderApp(`/goals/${read.id}`);

    const progress = await screen.findByRole('region', { name: 'Прогресс' });
    const bar = within(progress).getByRole('progressbar', { name: 'Читать' });
    expect(bar).not.toHaveAttribute('aria-valuenow');
    expect(bar).toHaveAttribute('aria-valuetext', 'прошло 44 % года');
    expect(within(progress).queryByRole('textbox')).not.toBeInTheDocument();
  });

  it('saves the current value typed with a decimal comma', async () => {
    today(JUNE_10);
    const weight = numberGoalRow(1, 'Вес', 2026, { start: 90, target: 80, current: 90 });
    seed([health], [weight]);
    const user = userEvent.setup();

    renderApp(`/goals/${weight.id}`);
    const field = await screen.findByRole('textbox', { name: 'Текущее значение' });
    await user.clear(field);
    await user.type(field, '87,5{Enter}');

    await waitFor(() => {
      expect(syncServer.operations('goal').map((operation) => operation.fields)).toEqual([
        { current: 87.5 },
      ]);
    });
    expect(await screen.findByText('25 %')).toBeInTheDocument();
  });

  it('says «Недопустимое значение» for a current value that is no number, and saves nothing', async () => {
    today(JUNE_10);
    const weight = numberGoalRow(1, 'Вес', 2026, { start: 90, target: 80, current: 90 });
    seed([health], [weight]);
    const user = userEvent.setup();

    renderApp(`/goals/${weight.id}`);
    const field = await screen.findByRole('textbox', { name: 'Текущее значение' });
    await user.clear(field);
    await user.type(field, 'много{Enter}');

    expect(await screen.findByText('Недопустимое значение')).toBeInTheDocument();
    expect(syncServer.operations('goal')).toEqual([]);
  });

  it('offers «Отметить достигнутой» once at 100 % or more, and marks it', async () => {
    today(JUNE_10);
    const run = numberGoalRow(1, 'Бег', 2026, { start: 0, target: 80, current: 82, unit: 'км' });
    seed([health], [run]);
    const user = userEvent.setup();

    renderApp(`/goals/${run.id}`);
    await user.click(await screen.findByRole('button', { name: 'Отметить достигнутой' }));

    await waitFor(() => {
      expect(syncServer.operations('goal').map((operation) => operation.fields)).toEqual([
        // The device's day goes with it: achieved offline, it counts in the month it was.
        { status: 'ACHIEVED', achievedOn: '2026-06-10' },
      ]);
    });
    // The page shows the local store's copy, which may re-render after the push went out.
    const status = screen.getByRole('combobox', { name: 'Статус' });
    await waitFor(() => {
      expect(status).toHaveDisplayValue('Достигнута');
    });
    expect(screen.queryByRole('button', { name: 'Отметить достигнутой' })).not.toBeInTheDocument();
  });

  it('changes the status, the name, the «Зачем» and the Life area', async () => {
    today(JUNE_10);
    const read = goalRow(1, 'Читать', 2026);
    seed([health, work], [read]);
    const user = userEvent.setup();

    renderApp(`/goals/${read.id}`);
    await user.selectOptions(await screen.findByRole('combobox', { name: 'Статус' }), 'Отменена');
    const name = screen.getByRole('textbox', { name: 'Название' });
    await user.clear(name);
    await user.type(name, 'Читать книги{Enter}');
    await user.type(screen.getByRole('textbox', { name: 'Зачем' }), 'Для себя');
    await user.tab();
    await user.selectOptions(screen.getByRole('combobox', { name: 'Сфера' }), 'Работа');

    await waitFor(() => {
      expect(syncServer.operations('goal').map((operation) => operation.fields)).toEqual([
        { status: 'DROPPED' },
        { name: 'Читать книги' },
        { why: 'Для себя' },
        { lifeAreaId: work.id },
      ]);
    });
  });

  it('keeps a past year’s Goal editable', async () => {
    today(JUNE_10);
    const old = numberGoalRow(1, 'Вес', 2025, { start: 90, target: 80, current: 85 });
    seed([health], [old]);
    const user = userEvent.setup();

    renderApp(`/goals/${old.id}`);
    const field = await screen.findByRole('textbox', { name: 'Текущее значение' });
    await user.clear(field);
    await user.type(field, '84{Enter}');
    await user.selectOptions(screen.getByRole('combobox', { name: 'Статус' }), 'На паузе');

    await waitFor(() => {
      expect(syncServer.operations('goal').map((operation) => operation.fields)).toEqual([
        { current: 84 },
        { status: 'PAUSED' },
      ]);
    });
    const bar = screen.getByRole('progressbar', { name: 'Вес' });
    await waitFor(() => {
      expect(bar).toHaveAttribute('aria-valuetext', '60 %, прошло 100 % года');
    });
  });

  it('deletes it after «Удалить «Бег»?» and goes back to the hub', async () => {
    today(JUNE_10);
    const run = goalRow(1, 'Бег', 2026);
    seed([health], [run]);
    const user = userEvent.setup();
    const app = renderApp(`/goals/${run.id}`);

    await user.click(await screen.findByRole('button', { name: 'Удалить' }));
    const sheet = screen.getByRole('dialog', { name: 'Удалить «Бег»?' });
    await user.click(within(sheet).getByRole('button', { name: 'Удалить' }));

    await waitFor(() => {
      expect(syncServer.operations('goal')).toEqual([{ table: 'goal', id: run.id, op: 'delete' }]);
    });
    expect(app.location()).toBe('/goals');
  });

  it('says there is no such Goal', async () => {
    today(JUNE_10);
    seed([health]);

    renderApp('/goals/90a10000-0000-4000-8000-000000000099');

    expect(await screen.findByText('Такой цели нет')).toBeInTheDocument();
  });
});

describe('Deleting a Life area with Goals', () => {
  it('says its Goals go to «Без сферы», after the ratings it deletes', async () => {
    today(DECEMBER_20);
    seed(
      [health, money],
      [
        goalRow(1, 'Копить', 2026, { lifeAreaId: money.id }),
        goalRow(2, 'Инвестировать', 2025, { lifeAreaId: money.id }),
        goalRow(3, 'Бег', 2026, { lifeAreaId: health.id }),
      ],
      [areaRatingRow(money, '2026-12', 5)],
    );
    const user = userEvent.setup();

    renderApp('/goals/areas');
    const section = await screen.findByRole('region', { name: 'Сферы' });
    await within(section).findByRole('list', { name: 'Сферы' });
    await user.click(within(section).getByRole('button', { name: 'Изменить' }));
    await user.click(within(section).getByRole('button', { name: 'Удалить «Деньги»' }));

    const sheet = screen.getByRole('dialog', { name: 'Удалить «Деньги»?' });
    expect(
      within(sheet).getByText('1 оценка будет удалена, 2 цели перейдут в «Без сферы».'),
    ).toBeInTheDocument();
  });

  it('says only the Goals when it has no ratings', async () => {
    today(DECEMBER_20);
    seed([health, money], [goalRow(1, 'Копить', 2026, { lifeAreaId: money.id })]);
    const user = userEvent.setup();

    renderApp('/goals/areas');
    const section = await screen.findByRole('region', { name: 'Сферы' });
    await within(section).findByRole('list', { name: 'Сферы' });
    await user.click(within(section).getByRole('button', { name: 'Изменить' }));
    await user.click(within(section).getByRole('button', { name: 'Удалить «Деньги»' }));

    const sheet = screen.getByRole('dialog', { name: 'Удалить «Деньги»?' });
    expect(within(sheet).getByText('1 цель перейдёт в «Без сферы».')).toBeInTheDocument();
  });

  it('moves its Goals to «Без сферы» on the hub', async () => {
    today(JUNE_10);
    seed([health, money], [goalRow(1, 'Копить', 2026, { lifeAreaId: money.id })]);
    const user = userEvent.setup();

    renderApp('/goals/areas');
    const section = await screen.findByRole('region', { name: 'Сферы' });
    await within(section).findByRole('list', { name: 'Сферы' });
    await user.click(within(section).getByRole('button', { name: 'Изменить' }));
    await user.click(within(section).getByRole('button', { name: 'Удалить «Деньги»' }));
    await user.click(
      within(screen.getByRole('dialog', { name: 'Удалить «Деньги»?' })).getByRole('button', {
        name: 'Удалить',
      }),
    );
    await waitFor(() => {
      expect(syncServer.row('goal', goalRow(1, '', 2026).id)).toMatchObject({ lifeAreaId: null });
    });
    await user.click(
      within(screen.getByRole('banner')).getByRole('link', { name: /Цели и сферы/ }),
    );

    const region = await goalsOfYear(2026);
    await waitFor(() => {
      expect(sectionsIn(region)).toEqual([{ area: 'Без сферы', goals: rows('Копить') }]);
    });
  });
});

describe('The store upgrade that adds Goals', () => {
  it('keeps a change still waiting in the store of the app version before it', async () => {
    today(JUNE_10);
    // The store as the app before Goals created it (schema version 12), with a Life area renamed
    // offline and not sent yet.
    await upgradeStoreFrom(12, async (older) => {
      await older.table('goals_profile').put(goalsProfileRow(true));
      await older.table('life_area').put({ ...work, name: 'Карьера' });
      await older
        .table('outbox')
        .add({ table: 'life_area', id: work.id, op: 'upsert', fields: { name: 'Карьера' } });
    });
    seed([work], [goalRow(1, 'Повышение', 2026, { lifeAreaId: work.id })]);

    renderApp('/goals');

    await waitFor(() => {
      expect(syncServer.row('life_area', work.id)).toMatchObject({ name: 'Карьера' });
    });
    // The upgraded store has the new table: the pull brings the Goal.
    const region = await goalsOfYear(2026);
    await waitFor(() => {
      expect(sectionsIn(region)).toEqual([{ area: 'Карьера', goals: rows('Повышение') }]);
    });
  });
});
