import { screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { describe, expect, it, vi } from 'vitest';
import {
  choosePerson,
  expectLeft,
  expectRows,
  HISTORY,
  leftRow,
  NEXT,
  openNewCourse,
  scheduleRow,
  seedCourse,
  setUpLessonsTests,
} from '@/test/lessons';
import { renderApp } from '@/test/renderApp';
import { syncServer } from '@/test/syncServer';

// The count of paid Lessons left in the list `/lessons`, and a Course's screen with its next
// Lessons and its history (spec #330, ticket #333). The rule itself: courseLessons.test.ts.

setUpLessonsTests();

/** The value at the right of the list's row `name`. */
async function countOf(name: string): Promise<HTMLElement> {
  const row = await screen.findByRole('link', { name: new RegExp(`^${name}`) });
  return within(row).getByText(/урок|долг/);
}

async function expectCount(name: string, count: string) {
  await waitFor(async () => {
    expect((await countOf(name)).textContent).toBe(count);
  });
}

describe('The count of paid Lessons left in the list', () => {
  it.each([
    [6, '6 уроков'],
    [1, '1 урок'],
    [3, '3 урока'],
    [21, '21 урок'],
  ])('%i reads «%s», grey', async (alreadyPaid, count) => {
    seedCourse('Керамика', { alreadyPaid });
    renderApp('/lessons');

    await expectCount('Керамика', count);
    expect(await countOf('Керамика')).toHaveClass('text-secondary-label');
  });

  it.each([
    ['FIRST_UNPAID', 0, '0 уроков', 'text-attention'],
    ['LAST_PAID', 0, '0 уроков', 'text-attention'],
    ['LAST_PAID', 1, '1 урок', 'text-attention'],
    ['LAST_PAID', 2, '2 урока', 'text-secondary-label'],
    ['LAST_PAID', -1, 'долг 1', 'text-destructive'],
  ])('due at %s, %i reads «%s» in %s', async (dueAt, alreadyPaid, count, color) => {
    seedCourse('Керамика', { dueAt, alreadyPaid });
    renderApp('/lessons');

    await expectCount('Керамика', count);
    expect(await countOf('Керамика')).toHaveClass(color);
  });

  it('of a finished Course is never orange: no Payment is near', async () => {
    seedCourse('Керамика', { finishedDay: '2026-12-20' });
    seedCourse('Плавание', { finishedDay: '2026-12-20', alreadyPaid: -1 });
    renderApp('/lessons/finished');

    await expectCount('Керамика', '0 уроков');
    expect(await countOf('Керамика')).toHaveClass('text-secondary-label');
    expect(await countOf('Плавание')).toHaveClass('text-destructive');
  });

  it('below zero is a debt, red', async () => {
    seedCourse('Плавание', { alreadyPaid: 1, weekdays: [5] });
    renderApp('/lessons');

    // 4, 11 and 18 December.
    await expectCount('Плавание', 'долг 2');
    expect(await countOf('Плавание')).toHaveClass('text-destructive');
  });

  it('uses each schedule version for its own days', async () => {
    const swimming = seedCourse('Плавание', { alreadyPaid: 10, weekdays: [1] });
    syncServer.seed('course_schedule', [
      scheduleRow(swimming.id, [1]),
      scheduleRow(swimming.id, [2, 4], '2026-12-15'),
    ]);
    renderApp('/lessons');

    // Mondays 7 and 14; then 15, 17, 22 and 24 December.
    await expectCount('Плавание', '4 урока');
  });

  it('goes down at the device’s midnight, on the open list, with no connection', async () => {
    vi.setSystemTime(new Date(2026, 11, 25, 23, 59, 59, 0));
    seedCourse('Плавание', { alreadyPaid: 2, weekdays: [5], firstDay: '2026-12-25' });
    renderApp('/lessons');
    await expectCount('Плавание', '2 урока');
    syncServer.goOffline();

    // Only `Date` is faked: the real timer set for a second later fires with the clock moved on.
    vi.setSystemTime(new Date(2026, 11, 26, 0, 0, 0, 0));
    await waitFor(
      async () => {
        expect((await countOf('Плавание')).textContent).toBe('1 урок');
      },
      { timeout: 3000 },
    );
  });
});

describe('A Course’s screen', () => {
  it('shows what is left, the nearest three Lessons and the past ones, newest first', async () => {
    const olympiad = seedCourse('Подготовка к олимпиаде', {
      alreadyPaid: 6,
      weekdays: [1, 3, 5],
      firstDay: '2026-12-16',
    });
    renderApp(`/lessons/${olympiad.id}`);

    await expectLeft('2');
    await expectRows(NEXT, ['Пт, 25 декабря', 'Пн, 28 декабря', 'Ср, 30 декабря', 'Добавить урок']);
    await expectRows(HISTORY, [
      'Ср, 23 декабря | −1',
      'Пн, 21 декабря | −1',
      'Пт, 18 декабря | −1',
      'Ср, 16 декабря | −1',
    ]);
    expect(screen.queryByRole('button', { name: 'Показать все' })).not.toBeInTheDocument();
  });

  it('says a debt in red', async () => {
    const swimming = seedCourse('Плавание', { alreadyPaid: -1 });
    renderApp(`/lessons/${swimming.id}`);

    expect(within(await leftRow()).getByText('долг 1')).toHaveClass('text-destructive');
  });

  it('just created has neither past Lessons nor, without a schedule, next ones: only «Добавить урок»', async () => {
    const ceramics = seedCourse('Керамика', { firstDay: '2026-12-25' });
    renderApp(`/lessons/${ceramics.id}`);

    await expectLeft('0');
    expect(screen.queryByRole('region', { name: HISTORY })).not.toBeInTheDocument();
    await expectRows(NEXT, ['Добавить урок']);
  });

  it('shows the last 10 of a longer history, the rest in place with «Показать все»', async () => {
    const user = userEvent.setup();
    const swimming = seedCourse('Плавание', { weekdays: [2], firstDay: '2026-10-06' });
    renderApp(`/lessons/${swimming.id}`);

    const lastTen = [
      'Вт, 22 декабря | −1',
      'Вт, 15 декабря | −1',
      'Вт, 8 декабря | −1',
      'Вт, 1 декабря | −1',
      'Вт, 24 ноября | −1',
      'Вт, 17 ноября | −1',
      'Вт, 10 ноября | −1',
      'Вт, 3 ноября | −1',
      'Вт, 27 октября | −1',
      'Вт, 20 октября | −1',
    ];
    await screen.findByRole('region', { name: HISTORY });
    await expectRows(HISTORY, [...lastTen, 'Показать все']);

    await user.click(screen.getByRole('button', { name: 'Показать все' }));
    await expectRows(HISTORY, [...lastTen, 'Вт, 13 октября | −1', 'Вт, 6 октября | −1']);
  });

  it('names the year of a past Lesson in another year, not of the next ones', async () => {
    vi.setSystemTime(new Date(2026, 11, 31, 12, 0));
    const swimming = seedCourse('Плавание', { weekdays: [3], firstDay: '2026-12-30' });
    const first = renderApp(`/lessons/${swimming.id}`);
    await screen.findByRole('region', { name: HISTORY });
    await expectRows(HISTORY, ['Ср, 30 декабря | −1']);
    await expectRows(NEXT, ['Ср, 6 января', 'Ср, 13 января', 'Ср, 20 января', 'Добавить урок']);
    first.unmount();

    vi.setSystemTime(new Date(2027, 0, 1, 12, 0));
    renderApp(`/lessons/${swimming.id}`);
    await screen.findByRole('region', { name: HISTORY });
    await expectRows(HISTORY, ['Ср, 30 декабря 2026 | −1']);
  });

  it('moves today’s Lesson to the history once the day is over', async () => {
    vi.setSystemTime(new Date(2026, 11, 25, 23, 30));
    const swimming = seedCourse('Плавание', {
      alreadyPaid: 1,
      weekdays: [5],
      firstDay: '2026-12-25',
    });
    renderApp(`/lessons/${swimming.id}`);
    await expectLeft('1');
    await expectRows(NEXT, ['Пт, 25 декабря', 'Пт, 1 января', 'Пт, 8 января', 'Добавить урок']);

    vi.setSystemTime(new Date(2026, 11, 26, 0, 30));
    document.dispatchEvent(new Event('visibilitychange'));

    await screen.findByRole('region', { name: HISTORY });
    await expectRows(HISTORY, ['Пт, 25 декабря | −1']);
    await expectRows(NEXT, ['Пт, 1 января', 'Пт, 8 января', 'Пт, 15 января', 'Добавить урок']);
    await expectLeft('0');
  });
});

it('sends nothing computed: neither the count nor a Lesson goes to the server', async () => {
  const user = userEvent.setup();
  async function addOnFridays(name: string) {
    const sheet = await openNewCourse(user);
    await user.type(sheet.getByRole('textbox', { name: 'Название' }), name);
    await choosePerson(user, sheet, 'Анна');
    await user.click(sheet.getByRole('button', { name: 'Пятница' }));
    await user.click(sheet.getByRole('button', { name: 'Готово' }));
    await expectCount(name, '0 уроков');
  }
  renderApp('/lessons');
  await addOnFridays('Керамика');

  // Eight days later: 25 December and 1 January are over.
  vi.setSystemTime(new Date(2027, 0, 2, 8, 0));
  document.dispatchEvent(new Event('visibilitychange'));
  await expectCount('Керамика', 'долг 2');

  // The Outbox goes in order, so once the second Course is there, all before it is too.
  await addOnFridays('Йога');
  const course = [
    'course: alreadyPaid, childId, dueAt, firstDay, icon, iconColor, memberId, name,',
    'packageCurrency, packageLessons, packageSum',
  ].join(' ');
  const schedule = 'course_schedule: appliesFrom, changedOn, courseId, weekdays';
  await waitFor(() => {
    expect(
      syncServer.pushes
        .flatMap(({ operations }) => operations)
        .map(
          ({ table, fields }) =>
            `${table}: ${Object.keys(fields ?? {})
              .sort()
              .join(', ')}`,
        ),
    ).toEqual([course, schedule, course, schedule]);
  });
});
