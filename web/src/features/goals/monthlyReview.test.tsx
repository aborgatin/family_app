import { screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { nameBasedId } from '@/shared/sync';
import {
  anna,
  boris,
  invitesHandler,
  itemRow,
  membersHandler,
  sessionHandler,
} from '@/test/fixtures';
import {
  areaRatingRow,
  checkInRow,
  goalListRow,
  goalRow,
  goalsProfileRow,
  habitRow,
  lifeAreaRow,
  monthlyReviewRow,
} from '@/test/goals';
import { upgradeStoreFrom } from '@/test/olderStore';
import { renderApp } from '@/test/renderApp';
import { server } from '@/test/server';
import { syncServer } from '@/test/syncServer';

// The Monthly review (spec #151, ticket #162): «Итоги: ноябрь 2026» with «Как прошёл месяц» and
// the three answers, and the archive «Итоги» (`/goals/reviews`) from «⋯» → «Все итоги».

const DECEMBER_20 = new Date(2026, 11, 20, 10, 0);

const health = lifeAreaRow(1, 'Здоровье и спорт');
const work = lifeAreaRow(2, 'Работа');
const money = lifeAreaRow(3, 'Деньги');

beforeEach(() => {
  document.cookie = 'XSRF-TOKEN=token-from-server';
  server.use(sessionHandler({ bootstrapRequired: false, member: anna }).handler);
  server.use(membersHandler([anna, boris]), invitesHandler([]));
  vi.useFakeTimers({ toFake: ['Date'], now: DECEMBER_20 });
  syncServer.seed('goals_profile', [goalsProfileRow(true)]);
});
afterEach(() => {
  vi.useRealTimers();
  document.cookie = 'XSRF-TOKEN=; expires=Thu, 01 Jan 1970 00:00:00 GMT';
});

async function answer(name: string) {
  return screen.findByRole('textbox', { name });
}

/**
 * «Как прошёл месяц» once it shows `shown`: it is left out while the store is still empty, so the
 * section is looked up after the text appears.
 */
async function summary(shown: string) {
  await screen.findByText(shown);
  return screen.getByRole('region', { name: 'Как прошёл месяц' });
}

describe('The answers', () => {
  it('saves «Что получилось» in the month’s review, with the id every device gives it', async () => {
    const user = userEvent.setup();
    renderApp('/goals/reviews/2026-12');

    await user.type(await answer('Что получилось'), '  Бегала три раза в неделю ');
    await user.tab();

    await waitFor(() => {
      expect(syncServer.operations('monthly_review')).toEqual([
        {
          table: 'monthly_review',
          // The UUID v5 of the month in the Member's id: two devices write one row.
          id: nameBasedId(anna.id, '2026-12'),
          op: 'upsert',
          fields: { month: '2026-12', worked: 'Бегала три раза в неделю' },
        },
      ]);
    });
  });

  it('shows the answers saved and changes one, sending only it', async () => {
    const review = monthlyReviewRow('2026-11', { worked: 'Бегала', focus: 'Сон' });
    syncServer.seed('monthly_review', [review]);
    const user = userEvent.setup();
    renderApp('/goals/reviews/2026-11');

    await waitFor(async () => {
      expect(await answer('Что получилось')).toHaveValue('Бегала');
    });
    expect(await answer('Фокус на следующий месяц')).toHaveValue('Сон');
    await user.type(await answer('Что не получилось'), 'Не читала');
    await user.tab();

    await waitFor(() => {
      expect(syncServer.operations('monthly_review')).toEqual([
        { table: 'monthly_review', id: review.id, op: 'upsert', fields: { didnt: 'Не читала' } },
      ]);
    });
  });

  it('clears an answer left blank', async () => {
    const review = monthlyReviewRow('2026-12', { worked: 'Бегала' });
    syncServer.seed('monthly_review', [review]);
    const user = userEvent.setup();
    renderApp('/goals/reviews/2026-12');

    const worked = await answer('Что получилось');
    await waitFor(() => {
      expect(worked).toHaveValue('Бегала');
    });
    await user.clear(worked);
    await user.tab();

    await waitFor(() => {
      expect(syncServer.row('monthly_review', review.id)).toMatchObject({ worked: null });
    });
  });

  it('says «Слишком длинно» for an answer over 2000 characters, and saves nothing', async () => {
    const user = userEvent.setup();
    renderApp('/goals/reviews/2026-12');

    await user.click(await answer('Фокус на следующий месяц'));
    await user.paste('я'.repeat(2001));
    await user.tab();

    const section = screen.getByRole('region', { name: 'Фокус на следующий месяц' });
    expect(await within(section).findByRole('alert')).toHaveTextContent('Слишком длинно');
    expect(syncServer.operations('monthly_review')).toEqual([]);
  });

  it('saves an answer of exactly 2000 characters', async () => {
    const user = userEvent.setup();
    renderApp('/goals/reviews/2026-12');

    await user.click(await answer('Что получилось'));
    await user.paste('я'.repeat(2000));
    await user.tab();

    await waitFor(() => {
      expect(syncServer.operations('monthly_review')).toHaveLength(1);
    });
  });

  it('can’t be changed in a month other than the current and the previous one', async () => {
    syncServer.seed('monthly_review', [
      monthlyReviewRow('2026-10', { worked: 'Бегала', didnt: 'Не читала' }),
    ]);
    renderApp('/goals/reviews/2026-10');

    const worked = await answer('Что получилось');
    await waitFor(() => {
      expect(worked).toHaveValue('Бегала');
    });
    expect(worked).toHaveAttribute('readonly');
    expect(await answer('Что не получилось')).toHaveAttribute('readonly');
  });

  it('hides an answer left empty in a month that can’t be changed', async () => {
    syncServer.seed('monthly_review', [monthlyReviewRow('2026-10', { worked: 'Бегала' })]);
    renderApp('/goals/reviews/2026-10');

    await waitFor(async () => {
      expect(await answer('Что получилось')).toHaveValue('Бегала');
    });
    expect(screen.queryByRole('textbox', { name: 'Что не получилось' })).not.toBeInTheDocument();
    expect(
      screen.queryByRole('region', { name: 'Фокус на следующий месяц' }),
    ).not.toBeInTheDocument();
  });
});

describe('«Как прошёл месяц»', () => {
  it('shows each rated Life area’s change against the previous month', async () => {
    syncServer.seed('life_area', [health, work, money]);
    syncServer.seed('area_rating', [
      areaRatingRow(health, '2026-11', 7),
      areaRatingRow(health, '2026-10', 5),
      areaRatingRow(work, '2026-11', 4),
      areaRatingRow(work, '2026-10', 5),
      areaRatingRow(money, '2026-11', 6),
      areaRatingRow(money, '2026-10', 6),
    ]);
    renderApp('/goals/reviews/2026-11');

    const section = await summary('7 ↑2');
    expect(within(section).getByText('7 ↑2')).toBeInTheDocument();
    expect(within(section).getByText('4 ↓1')).toBeInTheDocument();
    expect(within(section).getByText('6 =')).toBeInTheDocument();
  });

  it('shows each Habit’s Check-ins in the month', async () => {
    const run = habitRow(1, 'Бег');
    syncServer.seed('habit', [run]);
    syncServer.seed('check_in', [
      checkInRow(run, '2026-10-31'),
      checkInRow(run, '2026-11-01'),
      checkInRow(run, '2026-11-15'),
    ]);
    renderApp('/goals/reviews/2026-11');

    const section = await summary('2 отметки');
    expect(within(section).getByText('Бег')).toBeInTheDocument();
    expect(within(section).getByText('2 отметки')).toBeInTheDocument();
  });

  it('shows the Goals achieved in the month and the steps done in it', async () => {
    const marathon = goalRow(1, 'Марафон', 2026, { status: 'ACHIEVED', achievedOn: '2026-11-30' });
    const book = goalRow(2, 'Книга', 2026, { status: 'ACHIEVED', achievedOn: '2026-12-01' });
    const steps = goalListRow(1, marathon);
    syncServer.seed('goal', [marathon, book]);
    syncServer.seed('list', [steps]);
    syncServer.seed('item', [
      stepRow(1, steps, new Date(2026, 10, 3, 12).toISOString()),
      stepRow(2, steps, new Date(2026, 10, 30, 23, 30).toISOString()),
      stepRow(3, steps, new Date(2026, 11, 1, 0, 30).toISOString()),
      stepRow(4, steps, null),
    ]);
    renderApp('/goals/reviews/2026-11');

    const section = await summary('Выполнено задач: 2');
    expect(within(section).getByText('Марафон')).toBeInTheDocument();
    expect(within(section).queryByText('Книга')).not.toBeInTheDocument();
    expect(within(section).getByText('Выполнено задач: 2')).toBeInTheDocument();
  });

  it('leaves out «Выполнено задач» when no step was done in the month', async () => {
    const run = habitRow(1, 'Бег');
    syncServer.seed('habit', [run]);
    renderApp('/goals/reviews/2026-11');

    const section = await summary('0 отметок');
    expect(within(section).getByText('Бег')).toBeInTheDocument();
    expect(within(section).queryByText(/Выполнено задач/)).not.toBeInTheDocument();
  });

  it('is left out when the month has nothing to show', async () => {
    renderApp('/goals/reviews/2026-11');

    expect(await answer('Что получилось')).toBeInTheDocument();
    await waitFor(() => {
      expect(screen.queryByRole('region', { name: 'Как прошёл месяц' })).not.toBeInTheDocument();
    });
  });
});

describe('The archive «Итоги»', () => {
  it('opens from «⋯» → «Все итоги» on the hub', async () => {
    const user = userEvent.setup();
    const app = renderApp('/goals');

    await user.click(await screen.findByRole('button', { name: 'Ещё' }));
    await user.click(await screen.findByRole('menuitem', { name: 'Все итоги' }));

    expect(app.location()).toBe('/goals/reviews');
    expect(await screen.findByRole('heading', { level: 1, name: 'Итоги' })).toBeInTheDocument();
  });

  it('lists the months, newest first, each opening its review', async () => {
    syncServer.seed('life_area', [health]);
    syncServer.seed('area_rating', [areaRatingRow(health, '2026-09', 5)]);
    syncServer.seed('monthly_review', [monthlyReviewRow('2025-12', { worked: 'Бегала' })]);
    const user = userEvent.setup();
    const app = renderApp('/goals/reviews');

    const list = await screen.findByRole('region', { name: 'Итоги' });
    await waitFor(() => {
      expect(
        within(list)
          .getAllByRole('link')
          .map((link) => link.textContent),
      ).toEqual(['Декабрь 2026', 'Ноябрь 2026', 'Сентябрь 2026', 'Декабрь 2025']);
    });
    await user.click(within(list).getByRole('link', { name: 'Сентябрь 2026' }));

    expect(app.location()).toBe('/goals/reviews/2026-09');
  });
});

describe('The store upgrade that adds Monthly reviews', () => {
  it('keeps a change still waiting in the store of the app version before it', async () => {
    const run = habitRow(1, 'Бег');
    // The store as the app before Monthly reviews created it (schema version 15), with a Check-in
    // made offline and not sent yet.
    await upgradeStoreFrom(15, async (older) => {
      await older.table('goals_profile').put(goalsProfileRow(true));
      await older.table('habit').put(run);
      const checkIn = checkInRow(run, '2026-12-20');
      await older.table('check_in').put(checkIn);
      await older.table('outbox').add({
        table: 'check_in',
        id: checkIn.id,
        op: 'upsert',
        fields: { habitId: run.id, day: '2026-12-20' },
      });
    });
    syncServer.seed('habit', [run]);
    syncServer.seed('monthly_review', [monthlyReviewRow('2026-12', { worked: 'Бегала' })]);

    renderApp('/goals/reviews/2026-12');

    await waitFor(() => {
      expect(syncServer.row('check_in', checkInRow(run, '2026-12-20').id)).toBeDefined();
    });
    // The upgraded store has the new table: the pull brings the review.
    await waitFor(async () => {
      expect(await answer('Что получилось')).toHaveValue('Бегала');
    });
  });
});

/** A step of the Goal list `list`, Done at `doneAt` (ISO) or open (`null`). */
function stepRow(n: number, list: { id: string }, doneAt: string | null) {
  return itemRow(n, list.id, `Шаг ${String(n)}`, {
    creatorId: anna.id,
    done: doneAt !== null,
    doneById: doneAt === null ? null : anna.id,
    doneAt,
  });
}
