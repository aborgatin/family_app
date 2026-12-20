import { screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { anna, boris, invitesHandler, membersHandler, sessionHandler } from '@/test/fixtures';
import { areaRatingRow, goalsProfileRow, lifeAreaRow } from '@/test/goals';
import { upgradeStoreFrom } from '@/test/olderStore';
import { renderApp } from '@/test/renderApp';
import { server } from '@/test/server';
import { syncServer } from '@/test/syncServer';

// Area ratings (spec #151, ticket #156): «Итоги месяца» (`/goals/reviews/:month`) with its
// «Оценки», the hub's wheel card, and the ratings a deleted Life area takes with it.

/** The device's time: the 3rd, so the month just ended is still asked about while unrated. */
const DECEMBER_3 = new Date(2026, 11, 3, 10, 0);
const DECEMBER_20 = new Date(2026, 11, 20, 10, 0);

const health = lifeAreaRow(1, 'Здоровье и спорт', { anchor: '8 — тренируюсь 3 раза в неделю' });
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
  ratings: ReturnType<typeof areaRatingRow>[] = [],
) {
  syncServer.seed('goals_profile', [goalsProfileRow(true)]);
  syncServer.seed('life_area', areas);
  if (ratings.length > 0) syncServer.seed('area_rating', ratings);
}

async function ratings() {
  return screen.findByRole('region', { name: 'Оценки' });
}

/** The 1–10 select of this Life area on the review. */
async function ratingOf(name: string) {
  return within(await ratings()).findByRole('combobox', { name });
}

describe('Opening «Итоги месяца»', () => {
  it('opens on the month just ended in the first days of a month while it has no rating', async () => {
    today(DECEMBER_3);
    seed([health]);
    const user = userEvent.setup();
    const app = renderApp('/goals');

    await user.click(await screen.findByRole('button', { name: 'Итоги месяца' }));

    expect(app.location()).toBe('/goals/reviews/2026-11');
    expect(
      await screen.findByRole('heading', { level: 1, name: 'Итоги: ноябрь 2026' }),
    ).toBeInTheDocument();
  });

  it('opens on the current month once the month just ended has a rating', async () => {
    today(DECEMBER_3);
    seed([health], [areaRatingRow(health, '2026-11', 7)]);
    const user = userEvent.setup();
    const app = renderApp('/goals');

    await screen.findByText(/ноябрь/);
    await user.click(screen.getByRole('button', { name: 'Итоги месяца' }));

    expect(app.location()).toBe('/goals/reviews/2026-12');
  });

  it('goes back to the hub', async () => {
    today(DECEMBER_20);
    seed([health]);
    const user = userEvent.setup();
    const app = renderApp('/goals/reviews/2026-12');

    await screen.findByRole('heading', { level: 1, name: 'Итоги: декабрь 2026' });
    await user.click(
      within(screen.getByRole('banner')).getByRole('link', { name: /Цели и сферы/ }),
    );
    expect(app.location()).toBe('/goals');
  });
});

describe('Rating the Life areas', () => {
  it('shows a 1–10 select per Life area, «—» while unrated, with the Anchor', async () => {
    today(DECEMBER_20);
    seed([work, health]);

    renderApp('/goals/reviews/2026-12');

    const select = await ratingOf('Здоровье и спорт');
    expect(select).toHaveDisplayValue('—');
    expect(
      within(select)
        .getAllByRole('option')
        .map((option) => option.textContent),
    ).toEqual(['—', '1', '2', '3', '4', '5', '6', '7', '8', '9', '10']);
    expect(
      within(await ratings())
        .getAllByRole('combobox')
        .map((s) => s.getAttribute('name')),
    ).toHaveLength(2);
    expect(within(await ratings()).getByText('8 — тренируюсь 3 раза в неделю')).toBeInTheDocument();
  });

  it('saves a rating of the month, with the id every device gives it', async () => {
    today(DECEMBER_20);
    seed([health, work]);
    const user = userEvent.setup();

    renderApp('/goals/reviews/2026-12');
    await user.selectOptions(await ratingOf('Работа'), '8');

    await waitFor(() => {
      expect(syncServer.operations('area_rating')).toEqual([
        {
          table: 'area_rating',
          // The UUID v5 of the month in the Life area's id: two devices write one row.
          id: 'c249ac52-c3b5-5ec4-a7f7-d9bc80e1e907',
          op: 'upsert',
          fields: { lifeAreaId: work.id, month: '2026-12', value: 8 },
        },
      ]);
    });
    expect(await ratingOf('Работа')).toHaveDisplayValue('8');
  });

  it('replaces the rating when saved again, sending only the value', async () => {
    today(DECEMBER_20);
    const rated = areaRatingRow(work, '2026-12', 8);
    seed([health, work], [rated]);
    const user = userEvent.setup();

    renderApp('/goals/reviews/2026-12');
    await waitFor(async () => {
      expect(await ratingOf('Работа')).toHaveDisplayValue('8');
    });
    await user.selectOptions(await ratingOf('Работа'), '6');

    await waitFor(() => {
      expect(syncServer.operations('area_rating')).toEqual([
        { table: 'area_rating', id: rated.id, op: 'upsert', fields: { value: 6 } },
      ]);
    });
  });

  it('takes a rating back with «—»', async () => {
    today(DECEMBER_20);
    const rated = areaRatingRow(work, '2026-12', 8);
    seed([work], [rated]);
    const user = userEvent.setup();

    renderApp('/goals/reviews/2026-12');
    await waitFor(async () => {
      expect(await ratingOf('Работа')).toHaveDisplayValue('8');
    });
    await user.selectOptions(await ratingOf('Работа'), '—');

    await waitFor(() => {
      expect(syncServer.operations('area_rating')).toEqual([
        { table: 'area_rating', id: rated.id, op: 'delete' },
      ]);
    });
  });

  it('rates again after «—» as the same row', async () => {
    today(DECEMBER_20);
    const rated = areaRatingRow(work, '2026-12', 8);
    seed([work], [rated]);
    const user = userEvent.setup();

    renderApp('/goals/reviews/2026-12');
    await waitFor(async () => {
      expect(await ratingOf('Работа')).toHaveDisplayValue('8');
    });
    await user.selectOptions(await ratingOf('Работа'), '—');
    await waitFor(() => {
      expect(syncServer.row('area_rating', rated.id)).toBeUndefined();
    });
    await user.selectOptions(await ratingOf('Работа'), '5');

    await waitFor(() => {
      expect(syncServer.row('area_rating', rated.id)).toMatchObject({ value: 5 });
    });
    expect(syncServer.operations('area_rating').map(({ id }) => id)).toEqual([rated.id, rated.id]);
  });

  it('shows last month’s rating as «было N»', async () => {
    today(DECEMBER_20);
    seed(
      [health, work],
      [areaRatingRow(health, '2026-11', 7), areaRatingRow(health, '2026-10', 3)],
    );

    renderApp('/goals/reviews/2026-12');

    const section = await ratings();
    expect(await within(section).findByText('было 7')).toBeInTheDocument();
    expect(within(section).queryByText('было 3')).not.toBeInTheDocument();
  });

  it('can’t change a month other than the current and the previous one', async () => {
    today(DECEMBER_20);
    seed([health], [areaRatingRow(health, '2026-10', 3)]);

    renderApp('/goals/reviews/2026-10');

    const select = await ratingOf('Здоровье и спорт');
    await waitFor(() => {
      expect(select).toHaveDisplayValue('3');
    });
    expect(select).toBeDisabled();
  });
});

describe('The wheel on the hub', () => {
  it('names the latest rated month and the month before it, each beside its line', async () => {
    today(DECEMBER_20);
    seed(
      [health, work, money],
      [
        areaRatingRow(health, '2026-11', 7),
        areaRatingRow(work, '2026-11', 5),
        areaRatingRow(health, '2026-10', 6),
      ],
    );

    renderApp('/goals');

    const card = await screen.findByRole('region', { name: 'Колесо сфер' });
    // The legend: «ноябрь» beside a sample of the solid line, «октябрь» of the dashed one.
    expect(await within(card).findByText('ноябрь')).toBeInTheDocument();
    expect(within(card).getByText('октябрь')).toBeInTheDocument();
    expect(within(card).getByRole('img', { name: 'Колесо сфер' })).toBeInTheDocument();
  });

  it('names only the latest month when the month before it has no rating', async () => {
    today(DECEMBER_20);
    seed([health], [areaRatingRow(health, '2026-12', 7)]);

    renderApp('/goals');

    const card = await screen.findByRole('region', { name: 'Колесо сфер' });
    expect(await within(card).findByText('декабрь')).toBeInTheDocument();
  });

  it('says so when nothing is rated yet', async () => {
    today(DECEMBER_20);
    seed([health, work]);

    renderApp('/goals');

    const card = await screen.findByRole('region', { name: 'Колесо сфер' });
    expect(await within(card).findByText('Оценок пока нет')).toBeInTheDocument();
  });
});

describe('Deleting a Life area with ratings', () => {
  it('says how many ratings go with it', async () => {
    today(DECEMBER_20);
    seed(
      [health, money],
      [
        areaRatingRow(money, '2026-11', 7),
        areaRatingRow(money, '2026-12', 5),
        areaRatingRow(health, '2026-12', 5),
      ],
    );
    const user = userEvent.setup();

    renderApp('/goals/areas');
    const section = await screen.findByRole('region', { name: 'Сферы' });
    await within(section).findByRole('list', { name: 'Сферы' });
    await user.click(within(section).getByRole('button', { name: 'Изменить' }));
    await user.click(within(section).getByRole('button', { name: 'Удалить «Деньги»' }));

    const sheet = screen.getByRole('dialog', { name: 'Удалить «Деньги»?' });
    expect(within(sheet).getByText('2 оценки будут удалены.')).toBeInTheDocument();
  });
});

describe('The store upgrade that adds Area ratings', () => {
  it('keeps a change still waiting in the store of the app version before it', async () => {
    today(DECEMBER_20);
    // The store as the app before Area ratings created it (schema version 11), with a Life area
    // renamed offline and not sent yet.
    await upgradeStoreFrom(11, async (older) => {
      await older.table('goals_profile').put(goalsProfileRow(true));
      await older.table('life_area').put({ ...work, name: 'Карьера' });
      await older
        .table('outbox')
        .add({ table: 'life_area', id: work.id, op: 'upsert', fields: { name: 'Карьера' } });
    });
    seed([work], [areaRatingRow(work, '2026-12', 8)]);

    renderApp('/goals/reviews/2026-12');

    await waitFor(() => {
      expect(syncServer.row('life_area', work.id)).toMatchObject({ name: 'Карьера' });
    });
    // The upgraded store has the new table: the pull brings the rating.
    await waitFor(async () => {
      expect(await ratingOf('Карьера')).toHaveDisplayValue('8');
    });
  });
});
