import { fireEvent, screen, waitFor, within } from '@testing-library/react';
import userEvent, { type UserEvent } from '@testing-library/user-event';
import { describe, expect, it, vi } from 'vitest';
import { localStore } from '@/shared/sync/localStore';
import { masha, UUID_V4 } from '@/test/fixtures';
import { bringToForeground } from '@/test/foreground';
import {
  breakRow,
  changeRow,
  expectLeft,
  expectRows,
  HISTORY,
  NEXT,
  seedCourse,
  setUpLessonsTests,
} from '@/test/lessons';
import { upgradeStoreFrom } from '@/test/olderStore';
import { renderApp } from '@/test/renderApp';
import { press, sheetClosed } from '@/test/sheet';
import { announceChanges, reconnect, syncServer } from '@/test/syncServer';

// Breaks of a Course (spec #330, ticket #337): the row «Перерыв» on its screen, its sheet, and what
// the lists show. Which Lessons a Break takes away: courseLessons.test.ts.

const TODAY = '2026-12-25';

setUpLessonsTests();

/** Маша's «Плавание» on Tuesdays since 8 December, 8 paid for: 8, 15 and 22 are over, 5 are left. */
function seedSwimming() {
  return seedCourse('Плавание', { firstDay: '2026-12-08', alreadyPaid: 8, weekdays: [2] });
}

const breakButton = () => screen.findByRole('button', { name: /^Перерыв/ });

/** Waits until the row «Перерыв» says `value`. */
async function expectBreak(value: string) {
  const row = await breakButton();
  await waitFor(() => {
    expect(row.textContent).toBe(`Перерыв${value}`);
  });
}

async function openBreak(user: UserEvent) {
  await user.click(await breakButton());
  return within(await screen.findByRole('dialog', { name: 'Перерыв' }));
}
type BreakSheet = Awaited<ReturnType<typeof openBreak>>;

const firstDay = (sheet: BreakSheet) => sheet.getByLabelText('Первый день');
const lastDay = (sheet: BreakSheet) => sheet.getByLabelText('Последний день');
const set = (field: HTMLElement, value: string) => fireEvent.change(field, { target: { value } });

/** The second line of the Course's row on the list the app shows. */
async function expectRowLine(line: string) {
  const row = await screen.findByRole('link', { name: /^Плавание/ });
  await waitFor(() => {
    expect(within(row).getByText(line)).toBeInTheDocument();
  });
}

describe('«Перерыв» on a Course’s screen', () => {
  it('is «нет» until one is set: then its days have no Lessons and the count stays', async () => {
    const user = userEvent.setup();
    const course = seedSwimming();
    renderApp(`/lessons/${course.id}`);
    await expectBreak('нет');

    const sheet = await openBreak(user);
    expect(firstDay(sheet)).toHaveValue(TODAY);
    expect(lastDay(sheet)).toHaveValue('');
    expect(sheet.queryByRole('button', { name: 'Удалить перерыв' })).not.toBeInTheDocument();
    set(firstDay(sheet), '2027-01-02');
    set(lastDay(sheet), '2027-01-10');
    await press(user, sheet, 'Готово');

    await sheetClosed();
    await expectBreak('2–10 января');
    await expectRows(NEXT, ['Вт, 29 декабря', 'Вт, 12 января', 'Вт, 19 января', 'Добавить урок']);
    await expectLeft('5');
    await waitFor(() => {
      expect(syncServer.operations('course_break')).toEqual([
        {
          table: 'course_break',
          id: expect.stringMatching(UUID_V4) as string,
          op: 'upsert',
          fields: { courseId: course.id, firstDay: '2027-01-02', lastDay: '2027-01-10' },
        },
      ]);
    });
  });

  it('without a last day says since when, and no Lesson is next from then on', async () => {
    const user = userEvent.setup();
    const course = seedSwimming();
    renderApp(`/lessons/${course.id}`);
    const sheet = await openBreak(user);
    set(firstDay(sheet), '2027-01-02');
    await press(user, sheet, 'Готово');

    await expectBreak('с 2 января');
    await expectRows(NEXT, ['Вт, 29 декабря', 'Добавить урок']);
    await waitFor(() => {
      expect(syncServer.rows('course_break')).toMatchObject([
        { firstDay: '2027-01-02', lastDay: null },
      ]);
    });
  });

  it.each([
    ['2026-12-28', '2027-01-10', '28 декабря – 10 января'],
    ['2027-01-02', '2027-01-02', '2 января'],
  ])('from %s to %s reads «%s»', async (from, to, text) => {
    const course = seedSwimming();
    syncServer.seed('course_break', [breakRow(course.id, from, to)]);
    renderApp(`/lessons/${course.id}`);

    await expectBreak(text);
  });

  it('changes the one there is, sending only what differs', async () => {
    const user = userEvent.setup();
    const course = seedSwimming();
    const holidays = breakRow(course.id, '2026-12-20');
    syncServer.seed('course_break', [holidays]);
    renderApp(`/lessons/${course.id}`);
    // The 22nd is in it.
    await expectLeft('6');

    const sheet = await openBreak(user);
    expect(firstDay(sheet)).toHaveValue('2026-12-20');
    // It may have ended before today.
    set(lastDay(sheet), '2026-12-21');
    await press(user, sheet, 'Готово');

    await expectBreak('нет');
    await expectLeft('5');
    await waitFor(() => {
      expect(syncServer.operations('course_break')).toMatchObject([
        { id: holidays.id, fields: { lastDay: '2026-12-21' } },
      ]);
    });
    expect(syncServer.operations('course_break')[0]?.fields).toEqual({ lastDay: '2026-12-21' });
  });

  it('recorded once it is over gives back the Lessons it took away', async () => {
    const user = userEvent.setup();
    const course = seedSwimming();
    renderApp(`/lessons/${course.id}`);
    await expectLeft('5');
    const sheet = await openBreak(user);
    set(firstDay(sheet), '2026-12-14');
    set(lastDay(sheet), '2026-12-20');
    await press(user, sheet, 'Готово');

    await expectLeft('6');
    await expectBreak('нет');
    await expectRows(HISTORY, ['Вт, 22 декабря | −1', 'Вт, 8 декабря | −1']);
    await waitFor(() => {
      expect(syncServer.rows('course_break')).toMatchObject([
        { firstDay: '2026-12-14', lastDay: '2026-12-20' },
      ]);
    });
  });

  it('is «нет» once the last day is over, and a new one leaves the ended one', async () => {
    const user = userEvent.setup();
    const course = seedSwimming();
    syncServer.seed('course_break', [breakRow(course.id, '2026-12-14', TODAY)]);
    renderApp(`/lessons/${course.id}`);
    await expectBreak('14–25 декабря');
    await expectLeft('7');

    vi.setSystemTime(new Date(2026, 11, 26, 0, 1));
    bringToForeground();
    await expectBreak('нет');
    const sheet = await openBreak(user);
    expect(firstDay(sheet)).toHaveValue('2026-12-26');
    await press(user, sheet, 'Готово');

    await expectBreak('с 26 декабря');
    await expectLeft('7');
    await waitFor(() => {
      expect(syncServer.rows('course_break')).toHaveLength(2);
    });
  });

  it('removes it after asking: its Lessons are back', async () => {
    const user = userEvent.setup();
    const course = seedSwimming();
    syncServer.seed('course_break', [breakRow(course.id, '2027-01-02', '2027-01-10')]);
    renderApp(`/lessons/${course.id}`);
    await expectBreak('2–10 января');
    const sheet = await openBreak(user);
    await press(user, sheet, 'Удалить перерыв');
    const question = within(await screen.findByRole('dialog', { name: 'Удалить перерыв?' }));
    await press(user, question, 'Удалить');

    await sheetClosed();
    await expectBreak('нет');
    await expectRows(NEXT, ['Вт, 29 декабря', 'Вт, 5 января', 'Вт, 12 января', 'Добавить урок']);
    await waitFor(() => {
      expect(syncServer.rows('course_break')).toEqual([]);
    });
  });

  it('takes only days in order, from the Course’s first one to a year ahead', async () => {
    const user = userEvent.setup();
    const course = seedSwimming();
    renderApp(`/lessons/${course.id}`);
    const sheet = await openBreak(user);
    const first = 'Дата — не раньше первого дня занятия и не позже чем через год';
    const last = 'Последний день — не раньше первого и не позже чем через год';
    for (const [field, value, message] of [
      [firstDay(sheet), '2026-12-07', first],
      [firstDay(sheet), '2027-12-26', first],
      [firstDay(sheet), '', 'Заполните это поле'],
      [lastDay(sheet), '2026-12-24', last],
      [lastDay(sheet), '2027-12-26', last],
    ] as const) {
      set(firstDay(sheet), TODAY);
      set(lastDay(sheet), '');
      set(field, value);
      await press(user, sheet, 'Готово');
      expect(field).toHaveAccessibleDescription(message);
    }
    expect(syncServer.operations('course_break')).toEqual([]);
    set(firstDay(sheet), '2026-12-08');
    set(lastDay(sheet), '2027-12-25');
    await press(user, sheet, 'Готово');
    await sheetClosed();
  });

  it('works offline: kept across a restart, sent on reconnecting', async () => {
    const user = userEvent.setup();
    const course = seedSwimming();
    const first = renderApp(`/lessons/${course.id}`);
    await expectBreak('нет');
    syncServer.goOffline();
    const sheet = await openBreak(user);
    set(firstDay(sheet), '2027-01-02');
    await press(user, sheet, 'Готово');
    await expectBreak('с 2 января');
    first.unmount();

    renderApp(`/lessons/${course.id}`, { offline: true });
    await expectBreak('с 2 января');
    await expectRows(NEXT, ['Вт, 29 декабря', 'Добавить урок']);
    expect(syncServer.operations('course_break')).toEqual([]);
    reconnect();
    await waitFor(() => {
      expect(syncServer.rows('course_break')).toMatchObject([{ courseId: course.id }]);
    });
  });

  it.each([
    [
      'changes',
      async (user: UserEvent, sheet: BreakSheet) => {
        set(lastDay(sheet), '2027-01-03');
        await press(user, sheet, 'Готово');
      },
      { row: '2–3 января', next: ['Вт, 29 декабря', 'Вт, 5 января', 'Вт, 12 января'] },
      [{ firstDay: '2027-01-02', lastDay: '2027-01-03' }],
    ],
    [
      'deletes',
      async (user: UserEvent, sheet: BreakSheet) => {
        await press(user, sheet, 'Удалить перерыв');
        const question = within(await screen.findByRole('dialog', { name: 'Удалить перерыв?' }));
        await press(user, question, 'Удалить');
      },
      { row: 'нет', next: ['Вт, 29 декабря', 'Вт, 5 января', 'Вт, 12 января'] },
      [],
    ],
  ])('%s it offline: kept across a restart, sent on reconnecting', async (_, act, shown, sent) => {
    const user = userEvent.setup();
    const course = seedSwimming();
    syncServer.seed('course_break', [breakRow(course.id, '2027-01-02', '2027-01-10')]);
    const first = renderApp(`/lessons/${course.id}`);
    await expectBreak('2–10 января');
    syncServer.goOffline();
    await act(user, await openBreak(user));
    await sheetClosed();
    await expectBreak(shown.row);
    first.unmount();

    renderApp(`/lessons/${course.id}`, { offline: true });
    await expectBreak(shown.row);
    await expectRows(NEXT, [...shown.next, 'Добавить урок']);
    expect(syncServer.operations('course_break')).toEqual([]);
    reconnect();
    await waitFor(() => {
      expect(syncServer.operations('course_break')).toHaveLength(1);
    });
    expect(syncServer.rows('course_break')).toMatchObject(sent);
    await expectBreak(shown.row);
  });

  it('refused by the server because the other Member set one meanwhile, gives way to it', async () => {
    const user = userEvent.setup();
    const course = seedSwimming();
    renderApp(`/lessons/${course.id}`);
    await expectBreak('нет');
    syncServer.goOffline();
    const sheet = await openBreak(user);
    set(firstDay(sheet), '2027-01-05');
    await press(user, sheet, 'Готово');
    await expectBreak('с 5 января');
    syncServer.seed('course_break', [breakRow(course.id, '2027-01-02', '2027-01-10')]);
    syncServer.rejectWhen(
      ({ table }) => table === 'course_break' && { code: 'course_break.exists' },
    );
    reconnect();

    expect(
      await screen.findByText('Не удалось сохранить: у занятия уже есть перерыв'),
    ).toBeInTheDocument();
    await expectBreak('2–10 января');
  });
});

describe('The lists during a Break', () => {
  it.each(['/lessons', `/children/${masha.id}`])(
    'say until when it is instead of the weekdays: %s',
    async (path) => {
      const course = seedSwimming();
      const holidays = breakRow(course.id, '2026-12-23', '2027-01-10');
      syncServer.seed('course_break', [holidays]);
      renderApp(path);
      await expectRowLine('перерыв до 10 января');

      syncServer.change('course_break', holidays.id, { lastDay: null });
      await announceChanges();
      await expectRowLine('перерыв с 23 декабря');
    },
  );

  it('say the weekdays while it is still to come', async () => {
    const course = seedSwimming();
    syncServer.seed('course_break', [breakRow(course.id, '2026-12-26')]);
    renderApp('/lessons');

    await expectRowLine('вт');
  });
});

it('a Lesson moved out of the Break and held stays in the history', async () => {
  const course = seedSwimming();
  syncServer.seed('course_break', [breakRow(course.id, '2026-12-19')]);
  syncServer.seed('lesson_change', [changeRow(course.id, '2026-12-22', { day: '2026-12-18' })]);
  renderApp(`/lessons/${course.id}`);

  await expectRows(HISTORY, [
    'Пт, 18 декабря | Перенесён со вт, 22 декабря | −1',
    'Вт, 15 декабря | −1',
    'Вт, 8 декабря | −1',
  ]);
});

it('Breaks come to a device whose app was older than them', async () => {
  const course = seedSwimming();
  syncServer.seed('course_break', [breakRow(course.id, '2027-01-02')]);
  await upgradeStoreFrom(28, async (older) => {
    await older.table('child').put(masha);
    await older.table('course').put(course);
    await older.table('meta').put({ key: 'version', value: 100 });
  });
  renderApp(`/lessons/${course.id}`);

  await expectBreak('с 2 января');
});

it('Breaks leave this device with their Course, deleted by the other Member', async () => {
  const course = seedSwimming();
  syncServer.seed('course_break', [breakRow(course.id, '2027-01-02')]);
  renderApp(`/lessons/${course.id}`);
  await expectBreak('с 2 января');
  // The server's word that the Break went with it comes later than the Course's.
  syncServer.change('course', course.id, 'hidden');
  await announceChanges();

  expect(await screen.findByText('Такого занятия нет: возможно, его удалили.')).toBeInTheDocument();
  // No screen can show a Break without its Course, so the store itself is asked.
  await waitFor(async () => {
    expect(await localStore.rows('course_break').count()).toBe(0);
  });
});
