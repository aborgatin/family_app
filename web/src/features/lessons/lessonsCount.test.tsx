import { screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { anna, boris, masha, membersHandler, petya, sessionHandler } from '@/test/fixtures';
import { choosePerson, courseRow, openNewCourse, scheduleRow } from '@/test/lessons';
import { renderApp } from '@/test/renderApp';
import { server } from '@/test/server';
import { syncServer } from '@/test/syncServer';

// The count of paid Lessons left in the list `/lessons`, and a Course's screen with its next
// Lessons and its history (spec #330, ticket #333). The rule itself: courseLessons.test.ts.

const FRIDAY = new Date(2026, 11, 25, 12, 0);

beforeEach(() => {
  vi.useFakeTimers({ toFake: ['Date'], now: FRIDAY });
  document.cookie = 'XSRF-TOKEN=token-from-server';
  server.use(sessionHandler({ bootstrapRequired: false, member: anna }).handler);
  server.use(membersHandler([anna, boris]));
  syncServer.seed('member', [
    { id: anna.id, displayName: 'Анна', grammaticalGender: 'FEMININE' },
    { id: boris.id, displayName: 'Борис', grammaticalGender: 'MASCULINE' },
  ]);
  syncServer.seed('child', [petya, masha]);
});
afterEach(() => {
  vi.useRealTimers();
  document.cookie = 'XSRF-TOKEN=; expires=Thu, 01 Jan 1970 00:00:00 GMT';
});

/** Seeds a Course of Маша's with this schedule from its first day. */
function seedCourse(
  name: string,
  { weekdays = [], ...fields }: { weekdays?: number[] } & Record<string, unknown>,
) {
  const course = courseRow(name, fields);
  syncServer.seed('course', [course]);
  syncServer.seed('course_schedule', [scheduleRow(course.id, weekdays, course.firstDay)]);
  return course;
}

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

/** The rows of the section `header`, top to bottom, as text: title and value. */
function rowsOf(header: string): (string | null)[] {
  const [, cell] = screen.getByRole('region', { name: header }).children;
  return Array.from(cell?.children ?? [], (row) =>
    Array.from(row.children, (part) => part.textContent).join(' | '),
  );
}

async function expectRows(header: string, rows: string[]) {
  await waitFor(() => {
    expect(rowsOf(header)).toEqual(rows);
  });
}

/** The row «Осталось уроков», with its value. */
async function leftRow(): Promise<HTMLElement> {
  const label = await screen.findByText('Осталось уроков');
  const row = label.parentElement?.parentElement;
  if (!row) throw new Error('«Осталось уроков» is in no row');
  return row;
}

describe('The count of paid Lessons left in the list', () => {
  it.each([
    [6, '6 уроков'],
    [1, '1 урок'],
    [3, '3 урока'],
    [21, '21 урок'],
    [0, '0 уроков'],
  ])('%i reads «%s», grey', async (alreadyPaid, count) => {
    seedCourse('Керамика', { alreadyPaid });
    renderApp('/lessons');

    await expectCount('Керамика', count);
    expect(await countOf('Керамика')).toHaveClass('text-secondary-label');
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

    expect(await leftRow()).toHaveTextContent('Осталось уроков2');
    await expectRows('Ближайшие уроки', [
      'Пт, 25 декабря',
      'Пн, 28 декабря',
      'Ср, 30 декабря',
      'Добавить урок',
    ]);
    await expectRows('История', [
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

    expect(await leftRow()).toHaveTextContent('Осталось уроков0');
    expect(screen.queryByRole('region', { name: 'История' })).not.toBeInTheDocument();
    await expectRows('Ближайшие уроки', ['Добавить урок']);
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
    await screen.findByRole('region', { name: 'История' });
    await expectRows('История', [...lastTen, 'Показать все']);

    await user.click(screen.getByRole('button', { name: 'Показать все' }));
    await expectRows('История', [...lastTen, 'Вт, 13 октября | −1', 'Вт, 6 октября | −1']);
  });

  it('names the year of a past Lesson in another year, not of the next ones', async () => {
    vi.setSystemTime(new Date(2026, 11, 31, 12, 0));
    const swimming = seedCourse('Плавание', { weekdays: [3], firstDay: '2026-12-30' });
    const first = renderApp(`/lessons/${swimming.id}`);
    await screen.findByRole('region', { name: 'История' });
    await expectRows('История', ['Ср, 30 декабря | −1']);
    await expectRows('Ближайшие уроки', [
      'Ср, 6 января',
      'Ср, 13 января',
      'Ср, 20 января',
      'Добавить урок',
    ]);
    first.unmount();

    vi.setSystemTime(new Date(2027, 0, 1, 12, 0));
    renderApp(`/lessons/${swimming.id}`);
    await screen.findByRole('region', { name: 'История' });
    await expectRows('История', ['Ср, 30 декабря 2026 | −1']);
  });

  it('moves today’s Lesson to the history once the day is over', async () => {
    vi.setSystemTime(new Date(2026, 11, 25, 23, 30));
    const swimming = seedCourse('Плавание', {
      alreadyPaid: 1,
      weekdays: [5],
      firstDay: '2026-12-25',
    });
    renderApp(`/lessons/${swimming.id}`);
    expect(await leftRow()).toHaveTextContent('Осталось уроков1');
    await expectRows('Ближайшие уроки', [
      'Пт, 25 декабря',
      'Пт, 1 января',
      'Пт, 8 января',
      'Добавить урок',
    ]);

    vi.setSystemTime(new Date(2026, 11, 26, 0, 30));
    document.dispatchEvent(new Event('visibilitychange'));

    await screen.findByRole('region', { name: 'История' });
    await expectRows('История', ['Пт, 25 декабря | −1']);
    await expectRows('Ближайшие уроки', [
      'Пт, 1 января',
      'Пт, 8 января',
      'Пт, 15 января',
      'Добавить урок',
    ]);
    expect(await leftRow()).toHaveTextContent('Осталось уроков0');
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
