import { screen, waitFor, within } from '@testing-library/react';
import userEvent, { type UserEvent } from '@testing-library/user-event';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { nameBasedId } from '@/shared/sync';
import { localStore } from '@/shared/sync/localStore';
import { anna, boris, masha, membersHandler, sessionHandler, UUID_V4 } from '@/test/fixtures';
import { addedLessonRow, changeRow, courseRow, paymentRow, scheduleRow } from '@/test/lessons';
import { renderApp } from '@/test/renderApp';
import { server } from '@/test/server';
import { announceChanges, reconnect, syncServer } from '@/test/syncServer';

// Cancelled, moved and added Lessons on a Course's screen (spec #330, ticket #335): the sheet of a
// Lesson and «Добавить урок». The rule itself: courseLessons.test.ts.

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
  syncServer.seed('child', [masha]);
});
afterEach(() => {
  vi.useRealTimers();
  document.cookie = 'XSRF-TOKEN=; expires=Thu, 01 Jan 1970 00:00:00 GMT';
});

/**
 * Seeds Маша's Course «Плавание», on Tuesdays from 8 December with 8 Lessons paid for: on Friday
 * the 25th those of the 8th, 15th and 22nd are over, 5 are left.
 */
function seedSwimming({
  weekdays = [2],
  ...fields
}: { weekdays?: number[] } & Record<string, unknown> = {}) {
  const course = courseRow('Плавание', { firstDay: '2026-12-08', alreadyPaid: 8, ...fields });
  syncServer.seed('course', [course]);
  syncServer.seed('course_schedule', [scheduleRow(course.id, weekdays, course.firstDay)]);
  return course;
}

/** Opens the sheet of the Lesson whose row in the section `header` starts with `day`. */
async function openLesson(user: UserEvent, header: string, day: string) {
  const section = await screen.findByRole('region', { name: header });
  await user.click(await within(section).findByRole('button', { name: new RegExp(`^${day}`) }));
  return within(await screen.findByRole('dialog', { name: new RegExp(`^${day}`) }));
}
type LessonSheet = Awaited<ReturnType<typeof openLesson>>;

const NEXT = 'Ближайшие уроки';
const PAST = 'История';

async function openNewLesson(user: UserEvent) {
  await user.click(await screen.findByRole('button', { name: 'Добавить урок' }));
  return within(await screen.findByRole('dialog', { name: 'Добавить урок' }));
}

const choose = (user: UserEvent, sheet: LessonSheet, name: string) =>
  user.click(sheet.getByRole('radio', { name }));
const press = (user: UserEvent, sheet: LessonSheet, name: string) =>
  user.click(sheet.getByRole('button', { name }));
async function setDay(user: UserEvent, sheet: LessonSheet, label: string, day: string) {
  await user.clear(sheet.getByLabelText(label));
  if (day !== '') await user.type(sheet.getByLabelText(label), day);
}

async function closed() {
  await waitFor(() => {
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument();
  });
}

/** «Осталось уроков» on the screen reads `count`. */
async function expectLeft(count: string) {
  const label = await screen.findByText('Осталось уроков');
  await waitFor(() => {
    expect(label.parentElement?.parentElement).toHaveTextContent(`Осталось уроков${count}`);
  });
}

/** The rows of the section `header`, top to bottom: the day, its second line if any, the value. */
async function expectRows(header: string, rows: string[]) {
  await waitFor(() => {
    const [, cell] = screen.queryByRole('region', { name: header })?.children ?? [];
    expect(
      Array.from(cell?.children ?? [], (row) =>
        Array.from(row.querySelectorAll(':scope > span > span, :scope > span:not(:has(span))'))
          .map((part) => part.textContent)
          .join(' | '),
      ),
    ).toEqual(rows);
  });
}

describe('A cancelled Lesson', () => {
  it('stays paid: it uses up nothing, and the next one stands with «отменён»', async () => {
    const user = userEvent.setup();
    const course = seedSwimming();
    renderApp(`/lessons/${course.id}`);

    const sheet = await openLesson(user, NEXT, 'Вт, 29 декабря');
    expect(sheet.getAllByRole('radio').map((radio) => radio.closest('label')?.textContent)).toEqual(
      ['Состоится', 'Перенести', 'Отменить'],
    );
    expect(sheet.getByRole('radio', { name: 'Состоится' })).toBeChecked();
    expect(sheet.queryByRole('switch')).not.toBeInTheDocument();
    await choose(user, sheet, 'Отменить');
    expect(sheet.getByRole('switch', { name: 'Списать урок' })).not.toBeChecked();
    expect(sheet.getByText('Урок останется оплаченным.')).toBeInTheDocument();
    expect(sheet.queryByLabelText('Новая дата')).not.toBeInTheDocument();
    await press(user, sheet, 'Готово');

    await closed();
    await expectRows(NEXT, [
      'Вт, 29 декабря | отменён',
      'Вт, 5 января',
      'Вт, 12 января',
      'Добавить урок',
    ]);
    await waitFor(() => {
      expect(syncServer.operations('lesson_change')).toEqual([
        {
          table: 'lesson_change',
          id: nameBasedId(course.id, '2026-12-29'),
          op: 'upsert',
          fields: {
            courseId: course.id,
            scheduledDay: '2026-12-29',
            day: '2026-12-29',
            cancelled: true,
            stillCounts: false,
          },
        },
      ]);
    });
  });

  it('gives a past one back, or, with «Списать урок», still uses it up', async () => {
    const user = userEvent.setup();
    const course = seedSwimming();
    renderApp(`/lessons/${course.id}`);
    await expectLeft('5');

    const sheet = await openLesson(user, PAST, 'Вт, 15 декабря');
    expect(sheet.getByRole('radio', { name: 'Прошёл' })).toBeChecked();
    expect(sheet.queryByRole('radio', { name: 'Состоится' })).not.toBeInTheDocument();
    await choose(user, sheet, 'Отменить');
    await press(user, sheet, 'Готово');
    await expectLeft('6');
    await expectRows(PAST, [
      'Вт, 22 декабря | −1',
      'Вт, 15 декабря | отменён',
      'Вт, 8 декабря | −1',
    ]);
    await closed();

    const again = await openLesson(user, PAST, 'Вт, 15 декабря');
    expect(again.getByRole('radio', { name: 'Отменить' })).toBeChecked();
    await user.click(again.getByRole('switch', { name: 'Списать урок' }));
    expect(again.queryByText('Урок останется оплаченным.')).not.toBeInTheDocument();
    await press(user, again, 'Готово');

    await expectLeft('5');
    await expectRows(PAST, [
      'Вт, 22 декабря | −1',
      'Вт, 15 декабря | отменён, −1',
      'Вт, 8 декабря | −1',
    ]);
  });

  it('is undone with «Прошёл»', async () => {
    const user = userEvent.setup();
    const course = seedSwimming();
    const change = changeRow(course.id, '2026-12-15');
    syncServer.seed('lesson_change', [change]);
    renderApp(`/lessons/${course.id}`);
    await expectLeft('6');

    const sheet = await openLesson(user, PAST, 'Вт, 15 декабря');
    await choose(user, sheet, 'Прошёл');
    await press(user, sheet, 'Готово');

    await expectLeft('5');
    await expectRows(PAST, ['Вт, 22 декабря | −1', 'Вт, 15 декабря | −1', 'Вт, 8 декабря | −1']);
    await waitFor(() => {
      expect(syncServer.row('lesson_change', change.id)).toBeUndefined();
    });
  });
});

describe('A moved Lesson', () => {
  it('stands on its new day with the one it was moved from, and counts there', async () => {
    const user = userEvent.setup();
    const course = seedSwimming();
    renderApp(`/lessons/${course.id}`);

    const sheet = await openLesson(user, PAST, 'Вт, 22 декабря');
    await choose(user, sheet, 'Перенести');
    expect(sheet.getByLabelText('Новая дата')).toHaveValue('');
    expect(sheet.queryByRole('switch')).not.toBeInTheDocument();
    await setDay(user, sheet, 'Новая дата', '2026-12-31');
    await press(user, sheet, 'Готово');

    await expectLeft('6');
    await expectRows(NEXT, [
      'Вт, 29 декабря',
      'Чт, 31 декабря | Перенесён со вт, 22 декабря',
      'Вт, 5 января',
      'Добавить урок',
    ]);
    await expectRows(PAST, ['Вт, 15 декабря | −1', 'Вт, 8 декабря | −1']);

    vi.setSystemTime(new Date(2027, 0, 1, 12, 0));
    document.dispatchEvent(new Event('visibilitychange'));
    await expectLeft('4');
    await expectRows(PAST, [
      'Чт, 31 декабря 2026 | Перенесён со вт, 22 декабря | −1',
      'Вт, 29 декабря 2026 | −1',
      'Вт, 15 декабря 2026 | −1',
      'Вт, 8 декабря 2026 | −1',
    ]);
  });

  it('names the year of a day it was moved from in another year; «с» but «со вт», «со ср»', async () => {
    const course = seedSwimming({ weekdays: [1, 3] });
    syncServer.seed('lesson_change', [
      changeRow(course.id, '2026-12-30', { day: '2027-01-02' }),
      changeRow(course.id, '2026-12-28', { day: '2026-12-29' }),
    ]);
    renderApp(`/lessons/${course.id}`);

    await expectRows(NEXT, [
      'Вт, 29 декабря | Перенесён с пн, 28 декабря',
      'Сб, 2 января | Перенесён со ср, 30 декабря 2026',
      'Пн, 4 января',
      'Добавить урок',
    ]);
  });

  it('needs a day', async () => {
    const user = userEvent.setup();
    const course = seedSwimming();
    renderApp(`/lessons/${course.id}`);

    const sheet = await openLesson(user, NEXT, 'Вт, 29 декабря');
    await choose(user, sheet, 'Перенести');
    await press(user, sheet, 'Готово');

    expect(sheet.getByLabelText('Новая дата')).toBeInvalid();
    expect(sheet.getByLabelText('Новая дата')).toHaveAccessibleDescription('Заполните это поле');
    expect(syncServer.operations('lesson_change')).toEqual([]);
  });

  it('is moved again from its new day, still from the scheduled one', async () => {
    const user = userEvent.setup();
    const course = seedSwimming();
    const change = changeRow(course.id, '2026-12-29', { day: '2026-12-31' });
    syncServer.seed('lesson_change', [change]);
    renderApp(`/lessons/${course.id}`);

    const sheet = await openLesson(user, NEXT, 'Чт, 31 декабря');
    expect(sheet.getByRole('radio', { name: 'Перенести' })).toBeChecked();
    expect(sheet.getByLabelText('Новая дата')).toHaveValue('2026-12-31');
    await setDay(user, sheet, 'Новая дата', '2027-01-05');
    await press(user, sheet, 'Готово');

    await expectRows(NEXT, [
      'Вт, 5 января',
      'Вт, 5 января | Перенесён со вт, 29 декабря 2026',
      'Вт, 12 января',
      'Добавить урок',
    ]);
    await waitFor(() => {
      expect(syncServer.operations('lesson_change')).toEqual([
        { table: 'lesson_change', id: change.id, op: 'upsert', fields: { day: '2027-01-05' } },
      ]);
    });
  });

  it.each([
    ['«Состоится»', undefined],
    ['its own day', '2026-12-29'],
  ])('goes as scheduled again with %s', async (_, day) => {
    const user = userEvent.setup();
    const course = seedSwimming();
    const change = changeRow(course.id, '2026-12-29', { day: '2026-12-31' });
    syncServer.seed('lesson_change', [change]);
    renderApp(`/lessons/${course.id}`);

    const sheet = await openLesson(user, NEXT, 'Чт, 31 декабря');
    if (day === undefined) await choose(user, sheet, 'Состоится');
    else await setDay(user, sheet, 'Новая дата', day);
    await press(user, sheet, 'Готово');

    await expectRows(NEXT, ['Вт, 29 декабря', 'Вт, 5 января', 'Вт, 12 января', 'Добавить урок']);
    await waitFor(() => {
      expect(syncServer.row('lesson_change', change.id)).toBeUndefined();
    });
  });

  it('can be cancelled on its new day, then held there after all', async () => {
    const user = userEvent.setup();
    const course = seedSwimming();
    syncServer.seed('lesson_change', [changeRow(course.id, '2026-12-29', { day: '2026-12-31' })]);
    renderApp(`/lessons/${course.id}`);

    const sheet = await openLesson(user, NEXT, 'Чт, 31 декабря');
    await choose(user, sheet, 'Отменить');
    await press(user, sheet, 'Готово');
    await expectRows(NEXT, [
      'Чт, 31 декабря | Перенесён со вт, 29 декабря | отменён',
      'Вт, 5 января',
      'Вт, 12 января',
      'Добавить урок',
    ]);
    await closed();

    const again = await openLesson(user, NEXT, 'Чт, 31 декабря');
    await choose(user, again, 'Перенести');
    expect(again.getByLabelText('Новая дата')).toHaveValue('2026-12-31');
    await press(user, again, 'Готово');
    await expectRows(NEXT, [
      'Чт, 31 декабря | Перенесён со вт, 29 декабря',
      'Вт, 5 января',
      'Вт, 12 января',
      'Добавить урок',
    ]);
  });
});

describe('«Добавить урок»', () => {
  it('asks for the day only, today at first, also in a Course without a schedule', async () => {
    const user = userEvent.setup();
    const course = seedSwimming({ weekdays: [] });
    renderApp(`/lessons/${course.id}`);
    await expectRows(NEXT, ['Добавить урок']);

    const sheet = await openNewLesson(user);
    expect(sheet.getByLabelText('Дата')).toHaveValue('2026-12-25');
    expect(sheet.queryByRole('radio')).not.toBeInTheDocument();
    expect(sheet.queryByRole('switch')).not.toBeInTheDocument();
    await press(user, sheet, 'Готово');

    await closed();
    await expectRows(NEXT, ['Пт, 25 декабря', 'Добавить урок']);
    await expectLeft('8');
    await waitFor(() => {
      expect(syncServer.operations('lesson_change')).toEqual([
        {
          table: 'lesson_change',
          id: expect.stringMatching(UUID_V4) as string,
          op: 'upsert',
          fields: {
            courseId: course.id,
            scheduledDay: null,
            day: '2026-12-25',
            cancelled: false,
            stillCounts: false,
          },
        },
      ]);
    });
  });

  it('adds a second Lesson on a day that has one: both count', async () => {
    const user = userEvent.setup();
    const course = seedSwimming();
    renderApp(`/lessons/${course.id}`);
    await expectLeft('5');

    const sheet = await openNewLesson(user);
    await setDay(user, sheet, 'Дата', '2026-12-22');
    await press(user, sheet, 'Готово');

    await expectLeft('4');
    await expectRows(PAST, [
      'Вт, 22 декабря | −1',
      'Вт, 22 декабря | −1',
      'Вт, 15 декабря | −1',
      'Вт, 8 декабря | −1',
    ]);
  });

  it('adds nothing with «Отмена»', async () => {
    const user = userEvent.setup();
    const course = seedSwimming();
    renderApp(`/lessons/${course.id}`);

    await press(user, await openNewLesson(user), 'Отмена');

    await closed();
    expect(syncServer.operations('lesson_change')).toEqual([]);
  });

  it('adds one that can be cancelled, moved and deleted', async () => {
    const user = userEvent.setup();
    const course = seedSwimming({ weekdays: [] });
    const lesson = addedLessonRow(course.id, '2026-12-21');
    syncServer.seed('lesson_change', [lesson]);
    renderApp(`/lessons/${course.id}`);
    await expectLeft('7');

    const cancelling = await openLesson(user, PAST, 'Пн, 21 декабря');
    await choose(user, cancelling, 'Отменить');
    await press(user, cancelling, 'Готово');
    await expectLeft('8');
    await expectRows(PAST, ['Пн, 21 декабря | отменён']);
    await closed();

    const holding = await openLesson(user, PAST, 'Пн, 21 декабря');
    await choose(user, holding, 'Прошёл');
    await press(user, holding, 'Готово');
    await expectLeft('7');
    await closed();

    const moving = await openLesson(user, PAST, 'Пн, 21 декабря');
    await choose(user, moving, 'Перенести');
    expect(moving.getByLabelText('Новая дата')).toHaveValue('');
    await setDay(user, moving, 'Новая дата', '2026-12-24');
    await press(user, moving, 'Готово');
    // There is no scheduled day to say it was moved from.
    await expectRows(PAST, ['Чт, 24 декабря | −1']);
    await closed();

    await press(user, await openLesson(user, PAST, 'Чт, 24 декабря'), 'Удалить урок');
    const question = within(await screen.findByRole('dialog', { name: 'Удалить урок?' }));
    await user.click(question.getByRole('button', { name: 'Удалить' }));
    await closed();
    await expectLeft('8');
    expect(screen.queryByRole('region', { name: PAST })).not.toBeInTheDocument();
    await waitFor(() => {
      expect(syncServer.row('lesson_change', lesson.id)).toBeUndefined();
    });
  });

  it('only an added Lesson can be deleted', async () => {
    const user = userEvent.setup();
    const course = seedSwimming();
    renderApp(`/lessons/${course.id}`);

    const sheet = await openLesson(user, NEXT, 'Вт, 29 декабря');
    expect(sheet.queryByRole('button', { name: 'Удалить урок' })).not.toBeInTheDocument();
  });
});

describe('The day of an added or a moved Lesson', () => {
  const OUTSIDE = 'Дата — не раньше первого дня занятия и не позже чем через год';

  it.each([
    ['', 'Заполните это поле'],
    ['2026-12-07', OUTSIDE],
    ['2027-12-26', OUTSIDE],
  ])('«%s» is refused', async (day, message) => {
    const user = userEvent.setup();
    const course = seedSwimming();
    renderApp(`/lessons/${course.id}`);

    const adding = await openNewLesson(user);
    await setDay(user, adding, 'Дата', day);
    await press(user, adding, 'Готово');
    expect(adding.getByLabelText('Дата')).toHaveAccessibleDescription(message);
    await press(user, adding, 'Отмена');
    await closed();

    const moving = await openLesson(user, NEXT, 'Вт, 29 декабря');
    await choose(user, moving, 'Перенести');
    await setDay(user, moving, 'Новая дата', day);
    await press(user, moving, 'Готово');
    expect(moving.getByLabelText('Новая дата')).toHaveAccessibleDescription(message);
    expect(syncServer.operations('lesson_change')).toEqual([]);
  });

  it.each([
    ['2026-12-08', PAST, 'Вт, 8 декабря | −1'],
    ['2027-12-25', NEXT, 'Сб, 25 декабря'],
  ])('%s is taken', async (day, header, row) => {
    const user = userEvent.setup();
    const course = seedSwimming({ weekdays: [] });
    renderApp(`/lessons/${course.id}`);

    const sheet = await openNewLesson(user);
    await setDay(user, sheet, 'Дата', day);
    await press(user, sheet, 'Готово');

    await expectRows(header, header === NEXT ? [row, 'Добавить урок'] : [row]);
  });
});

it('keeps a day a little past the year ahead that another device gave the Lesson', async () => {
  const user = userEvent.setup();
  const course = seedSwimming();
  const change = changeRow(course.id, '2026-12-29', { day: '2027-12-26', cancelled: true });
  syncServer.seed('lesson_change', [change]);
  renderApp(`/lessons/${course.id}`);

  const sheet = await openLesson(user, NEXT, 'Вс, 26 декабря');
  await choose(user, sheet, 'Перенести');
  await press(user, sheet, 'Готово');

  await closed();
  await waitFor(() => {
    expect(syncServer.row('lesson_change', change.id)).toMatchObject({
      day: '2027-12-26',
      cancelled: false,
    });
  });
});

it('shows every later changed Lesson after the nearest three', async () => {
  const course = seedSwimming();
  syncServer.seed('lesson_change', [
    changeRow(course.id, '2027-02-02'),
    changeRow(course.id, '2027-02-09', { day: '2027-02-10' }),
    addedLessonRow(course.id, '2027-03-01'),
    // Its scheduled day has no Lesson: ignored.
    changeRow(course.id, '2027-02-03'),
  ]);
  renderApp(`/lessons/${course.id}`);

  await expectRows(NEXT, [
    'Вт, 29 декабря',
    'Вт, 5 января',
    'Вт, 12 января',
    'Вт, 2 февраля | отменён',
    'Ср, 10 февраля | Перенесён со вт, 9 февраля',
    'Пн, 1 марта',
    'Добавить урок',
  ]);
});

it('changes nothing with «Готово» right away, or with «Отмена»', async () => {
  const user = userEvent.setup();
  const course = seedSwimming();
  syncServer.seed('lesson_change', [changeRow(course.id, '2026-12-29', { day: '2026-12-31' })]);
  renderApp(`/lessons/${course.id}`);

  await press(user, await openLesson(user, NEXT, 'Чт, 31 декабря'), 'Готово');
  await closed();
  await press(user, await openLesson(user, NEXT, 'Вт, 5 января'), 'Готово');
  await closed();
  const sheet = await openLesson(user, NEXT, 'Вт, 5 января');
  await choose(user, sheet, 'Отменить');
  await press(user, sheet, 'Отмена');
  await closed();
  // The Outbox goes in order: once the Payment is there, anything before it would be.
  await user.click(screen.getByRole('button', { name: 'Отметить оплату' }));
  await user.click(await screen.findByRole('button', { name: 'Готово' }));

  await waitFor(() => {
    expect(syncServer.operations('course_payment')).toHaveLength(1);
  });
  expect(syncServer.operations('lesson_change')).toEqual([]);
});

it('stands above a Payment of the same day, both Lessons of a day apart', async () => {
  // React says there when two rows have one key.
  const complaints = vi.spyOn(console, 'error');
  const user = userEvent.setup();
  const course = seedSwimming();
  syncServer.seed('lesson_change', [addedLessonRow(course.id, '2026-12-22')]);
  syncServer.seed('course_payment', [paymentRow(course.id, 8, '2026-12-22')]);
  renderApp(`/lessons/${course.id}`);
  await expectLeft('12');

  // The first of the two rows is the added one: newest first.
  const rows = await screen.findAllByRole('button', { name: /^Вт, 22 декабря/ });
  expect(rows.map((row) => row.textContent)).toEqual([
    'Вт, 22 декабря−1',
    'Вт, 22 декабря−1',
    'Вт, 22 декабряОтметила Анна+8',
  ]);
  const [added, scheduled] = rows;
  if (added === undefined || scheduled === undefined) throw new Error('no rows');
  await user.click(added);
  expect(await screen.findByRole('button', { name: 'Удалить урок' })).toBeInTheDocument();
  await user.click(screen.getByRole('button', { name: 'Отмена' }));
  await closed();

  await user.click(scheduled);
  await screen.findByRole('dialog');
  expect(screen.queryByRole('button', { name: 'Удалить урок' })).not.toBeInTheDocument();
  expect(complaints).not.toHaveBeenCalled();
  complaints.mockRestore();
});

describe('Offline', () => {
  it('cancels, moves, adds and undoes, kept across a restart and sent on reconnecting', async () => {
    const user = userEvent.setup();
    const course = seedSwimming();
    const undone = changeRow(course.id, '2026-12-08');
    syncServer.seed('lesson_change', [undone]);
    const first = renderApp(`/lessons/${course.id}`);
    await expectLeft('6');
    syncServer.goOffline();

    const undoing = await openLesson(user, PAST, 'Вт, 8 декабря');
    await choose(user, undoing, 'Прошёл');
    await press(user, undoing, 'Готово');
    await closed();
    const cancelling = await openLesson(user, PAST, 'Вт, 15 декабря');
    await choose(user, cancelling, 'Отменить');
    await press(user, cancelling, 'Готово');
    await closed();
    const moving = await openLesson(user, NEXT, 'Вт, 29 декабря');
    await choose(user, moving, 'Перенести');
    await setDay(user, moving, 'Новая дата', '2026-12-31');
    await press(user, moving, 'Готово');
    await closed();
    const adding = await openNewLesson(user);
    await setDay(user, adding, 'Дата', '2026-12-24');
    await press(user, adding, 'Готово');
    await closed();
    first.unmount();

    renderApp(`/lessons/${course.id}`, { offline: true });
    const expectAll = async () => {
      // Paid 8; used up on the 8th, the 22nd and the 24th.
      await expectLeft('5');
      await expectRows(PAST, [
        'Чт, 24 декабря | −1',
        'Вт, 22 декабря | −1',
        'Вт, 15 декабря | отменён',
        'Вт, 8 декабря | −1',
      ]);
      await expectRows(NEXT, [
        'Чт, 31 декабря | Перенесён со вт, 29 декабря',
        'Вт, 5 января',
        'Вт, 12 января',
        'Добавить урок',
      ]);
    };
    await expectAll();
    expect(syncServer.operations('lesson_change')).toEqual([]);

    reconnect();
    await waitFor(() => {
      expect(
        syncServer
          .rows('lesson_change')
          .map((row) => row.day)
          .sort(),
      ).toEqual(['2026-12-15', '2026-12-24', '2026-12-31']);
    });
    await expectAll();
  });

  it('makes one row with the other Member’s change to the same Lesson, the last one winning', async () => {
    const user = userEvent.setup();
    const course = seedSwimming();
    renderApp(`/lessons/${course.id}`);
    await expectLeft('5');
    syncServer.goOffline();
    const sheet = await openLesson(user, PAST, 'Вт, 22 декабря');
    await choose(user, sheet, 'Отменить');
    await press(user, sheet, 'Готово');
    await expectLeft('6');

    syncServer.seed('lesson_change', [changeRow(course.id, '2026-12-22', { day: '2026-12-24' })]);
    reconnect();

    await waitFor(() => {
      expect(syncServer.rows('lesson_change')).toEqual([
        expect.objectContaining({ day: '2026-12-22', cancelled: true }),
      ]);
    });
    await expectRows(PAST, [
      'Вт, 22 декабря | отменён',
      'Вт, 15 декабря | −1',
      'Вт, 8 декабря | −1',
    ]);
  });

  it('leaves an added Lesson the other Member deleted meanwhile deleted', async () => {
    const user = userEvent.setup();
    const course = seedSwimming();
    const lesson = addedLessonRow(course.id, '2026-12-24');
    syncServer.seed('lesson_change', [lesson]);
    renderApp(`/lessons/${course.id}`);
    await expectLeft('4');
    syncServer.goOffline();
    const sheet = await openLesson(user, PAST, 'Чт, 24 декабря');
    await choose(user, sheet, 'Отменить');
    await press(user, sheet, 'Готово');
    await expectRows(PAST, [
      'Чт, 24 декабря | отменён',
      'Вт, 22 декабря | −1',
      'Вт, 15 декабря | −1',
      'Вт, 8 декабря | −1',
    ]);

    syncServer.change('lesson_change', lesson.id, 'deleted');
    reconnect();

    await expectRows(PAST, ['Вт, 22 декабря | −1', 'Вт, 15 декабря | −1', 'Вт, 8 декабря | −1']);
    expect(syncServer.operations('lesson_change')).toHaveLength(1);
    expect(syncServer.row('lesson_change', lesson.id)).toBeUndefined();
  });
});

it('leaves this device with its Course, deleted by the other Member', async () => {
  const course = seedSwimming();
  syncServer.seed('lesson_change', [changeRow(course.id, '2026-12-22')]);
  renderApp(`/lessons/${course.id}`);
  await expectLeft('6');
  // The server's word that the change went with it comes later than the Course's.
  syncServer.change('course', course.id, 'hidden');
  await announceChanges();

  expect(await screen.findByText('Такого занятия нет: возможно, его удалили.')).toBeInTheDocument();
  // No screen can show a change without its Course, so the store itself is asked.
  await waitFor(async () => {
    expect(await localStore.rows('lesson_change').count()).toBe(0);
  });
});
