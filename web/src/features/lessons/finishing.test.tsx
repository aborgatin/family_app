import { screen, waitFor, within } from '@testing-library/react';
import userEvent, { type UserEvent } from '@testing-library/user-event';
import { describe, expect, it, vi } from 'vitest';
import { nameBasedId } from '@/shared/sync';
import { anna, petya } from '@/test/fixtures';
import { bringToForeground } from '@/test/foreground';
import {
  addedLessonRow,
  breakRow,
  changeRow,
  expectLeft,
  expectRows,
  HISTORY,
  loadingUnder,
  NEXT,
  scheduleRow,
  seedCourse,
  setUpLessonsTests,
} from '@/test/lessons';
import { renderApp } from '@/test/renderApp';
import { press, sheetClosed } from '@/test/sheet';
import { announceChanges, reconnect, syncServer } from '@/test/syncServer';

// Finishing a Course and resuming it (spec #330, ticket #337): «Изменить», the list, «Завершённые»
// (`/lessons/finished`) and a finished Course's screen. The Child page: childCourses.test.tsx.

const TODAY = '2026-12-25';
const TOMORROW = '2026-12-26';

setUpLessonsTests();

/** Маша's «Плавание» on Tuesdays and Fridays since 15 December, 8 paid for, 5 left; today's a Lesson. */
function seedSwimming(fields: Record<string, unknown> = {}) {
  return seedCourse('Плавание', {
    firstDay: '2026-12-15',
    alreadyPaid: 8,
    weekdays: [2, 5],
    ...fields,
  });
}

/** The same Course finished on 22 December: 15, 18 and 22 used up three. */
function seedFinished(fields: Record<string, unknown> = {}) {
  const course = seedSwimming({ finishedDay: '2026-12-22', ...fields });
  syncServer.seed('course_schedule', [scheduleRow(course.id, [], '2026-12-23')]);
  return course;
}

async function openForm(user: UserEvent) {
  await user.click(await screen.findByRole('button', { name: 'Изменить' }));
  return within(await screen.findByRole('dialog', { name: 'Занятие' }));
}

async function finish(user: UserEvent) {
  await press(user, await openForm(user), 'Завершить занятие');
  await sheetClosed();
}

async function resume(user: UserEvent) {
  await press(user, await openForm(user), 'Возобновить занятие');
  await sheetClosed();
}

/** The Course's versions on the server, by day: «2026-12-15: 2,5». */
async function expectVersions(expected: string[]) {
  await waitFor(() => {
    expect(
      syncServer
        .rows('course_schedule')
        .map(({ appliesFrom, weekdays }) => `${String(appliesFrom)}: ${String(weekdays)}`)
        .sort(),
    ).toEqual(expected);
  });
}

/** The links of the screen, each as its whole text. */
async function expectLinks(expected: string[]) {
  await waitFor(() => {
    const main = within(screen.getByRole('main'));
    expect(main.queryAllByRole('link').map((row) => row.textContent)).toEqual(expected);
  });
}

describe('«Завершить занятие»', () => {
  it('takes effect after today, without a question: today’s Lesson still counts, none after it', async () => {
    const user = userEvent.setup();
    const course = seedSwimming();
    renderApp(`/lessons/${course.id}`);
    await screen.findByText('Маша · вт, пт');
    await finish(user);

    expect(await screen.findByText('Маша · вт, пт · завершено')).toBeInTheDocument();
    await expectLeft('5');
    await expectRows(NEXT, ['Пт, 25 декабря']);
    expect(screen.queryByRole('button', { name: /^Перерыв/ })).not.toBeInTheDocument();
    await waitFor(() => {
      expect(syncServer.rows('course')).toMatchObject([{ finishedDay: TODAY, resumedDay: null }]);
    });
    await expectVersions(['2026-12-15: 2,5', `${TOMORROW}: `]);
    expect(syncServer.operations('course_schedule')).toMatchObject([
      { id: nameBasedId(course.id, TOMORROW), fields: { changedOn: TODAY } },
    ]);

    vi.setSystemTime(new Date(2027, 0, 20, 12, 0));
    bringToForeground();
    await expectLeft('4');
    await expectRows(NEXT, []);
    await expectRows(HISTORY, [
      'Пт, 25 декабря 2026 | −1',
      'Вт, 22 декабря 2026 | −1',
      'Пт, 18 декабря 2026 | −1',
      'Вт, 15 декабря 2026 | −1',
    ]);
  });

  it('removes the schedule still to come, and the changes to Lessons after today only', async () => {
    const user = userEvent.setup();
    const course = seedSwimming();
    syncServer.seed('course_schedule', [scheduleRow(course.id, [1], '2027-01-01')]);
    const heldEarlier = changeRow(course.id, '2026-12-29', { day: '2026-12-24' });
    const addedBefore = addedLessonRow(course.id, '2026-12-23');
    const addedToday = addedLessonRow(course.id, TODAY);
    syncServer.seed('lesson_change', [
      heldEarlier,
      addedBefore,
      addedToday,
      changeRow(course.id, '2027-01-04'),
      addedLessonRow(course.id, TOMORROW),
      changeRow(course.id, '2027-01-11', { day: '2027-01-12' }),
    ]);
    renderApp(`/lessons/${course.id}`);
    await expectLeft('3');
    await finish(user);

    await expectRows(NEXT, ['Пт, 25 декабря', 'Пт, 25 декабря']);
    await expectLeft('3');
    await expectVersions(['2026-12-15: 2,5', `${TOMORROW}: `]);
    await waitFor(() => {
      expect(
        syncServer
          .rows('lesson_change')
          .map(({ id }) => id)
          .sort(),
      ).toEqual([heldEarlier.id, addedBefore.id, addedToday.id].sort());
    });
  });

  it('leaves a past Lesson moved past today not held: it uses up nothing', async () => {
    const user = userEvent.setup();
    const course = seedSwimming();
    syncServer.seed('lesson_change', [
      changeRow(course.id, '2026-12-22', { day: '2026-12-30' }),
      changeRow(course.id, '2026-12-18', { day: '2026-12-31', cancelled: true, stillCounts: true }),
    ]);
    renderApp(`/lessons/${course.id}`);
    await expectLeft('7');
    await finish(user);

    await expectRows(NEXT, ['Пт, 25 декабря']);
    await expectRows(HISTORY, [
      'Вт, 22 декабря | отменён',
      'Пт, 18 декабря | отменён',
      'Вт, 15 декабря | −1',
    ]);
    await expectLeft('7');
  });

  it('works offline: kept across a restart, sent on reconnecting', async () => {
    const user = userEvent.setup();
    const course = seedSwimming();
    const first = renderApp(`/lessons/${course.id}`);
    await screen.findByText('Маша · вт, пт');
    syncServer.goOffline();
    await finish(user);
    expect(await screen.findByText('Маша · вт, пт · завершено')).toBeInTheDocument();
    first.unmount();

    vi.setSystemTime(new Date(2026, 11, 30, 12, 0));
    renderApp(`/lessons/${course.id}`, { offline: true });
    await expectLeft('4');
    await resume(user);
    expect(await screen.findByText('Маша · вт, пт')).toBeInTheDocument();
    reconnect();
    await expectVersions(['2026-12-15: 2,5', `${TOMORROW}: `, '2026-12-30: 2,5']);
    await waitFor(() => {
      expect(syncServer.rows('course')).toMatchObject([
        { finishedDay: null, resumedDay: '2026-12-30' },
      ]);
    });
    // Each as of the day it was done on.
    expect(syncServer.operations('course_schedule').map(({ fields }) => fields?.changedOn)).toEqual(
      [TODAY, '2026-12-30'],
    );
  });
});

describe('«Изменить» of a finished Course', () => {
  it('has no schedule, and saving another field writes none', async () => {
    const user = userEvent.setup();
    const course = seedFinished({ finishedDay: TODAY });
    renderApp(`/lessons/${course.id}`);
    const form = await openForm(user);

    expect(form.queryByText('Расписание')).not.toBeInTheDocument();
    expect(form.queryByLabelText('Действует с')).not.toBeInTheDocument();
    expect(form.queryByRole('button', { name: 'Завершить занятие' })).not.toBeInTheDocument();
    await user.type(form.getByRole('textbox', { name: 'Название' }), ' 2');
    await press(user, form, 'Готово');

    await sheetClosed();
    await waitFor(() => {
      expect(syncServer.operations('course')).toMatchObject([{ fields: { name: 'Плавание 2' } }]);
    });
    expect(syncServer.operations('course_schedule')).toEqual([]);
  });

  it('finished by the other Member while the form is open, gets no schedule from it', async () => {
    const user = userEvent.setup();
    const course = seedSwimming();
    renderApp(`/lessons/${course.id}`);
    const form = await openForm(user);
    await user.click(form.getByRole('button', { name: 'Среда' }));
    syncServer.change('course', course.id, { finishedDay: TODAY });
    syncServer.seed('course_schedule', [scheduleRow(course.id, [], TOMORROW)]);
    await announceChanges();
    await form.findByRole('button', { name: 'Возобновить занятие' });
    await press(user, form, 'Готово');

    await sheetClosed();
    expect(syncServer.operations('course_schedule')).toEqual([]);
  });
});

describe('«Возобновить занятие»', () => {
  it('gives it the last weekdays from today; the days between have no Lessons, the history stays', async () => {
    const user = userEvent.setup();
    const course = seedFinished();
    renderApp(`/lessons/${course.id}`);
    await expectLeft('5');
    vi.setSystemTime(new Date(2027, 0, 8, 12, 0));
    bringToForeground();
    await resume(user);

    expect(await screen.findByText('Маша · вт, пт')).toBeInTheDocument();
    await expectRows(NEXT, ['Пт, 8 января', 'Вт, 12 января', 'Пт, 15 января', 'Добавить урок']);
    await expectRows(HISTORY, [
      'Вт, 22 декабря 2026 | −1',
      'Пт, 18 декабря 2026 | −1',
      'Вт, 15 декабря 2026 | −1',
    ]);
    await expectLeft('5');
    await waitFor(() => {
      expect(syncServer.rows('course')).toMatchObject([
        { finishedDay: null, resumedDay: '2027-01-08' },
      ]);
    });
    await expectVersions(['2026-12-15: 2,5', '2026-12-23: ', '2027-01-08: 2,5']);
  });

  it('on the day it was finished leaves the schedule as it was', async () => {
    const user = userEvent.setup();
    const course = seedSwimming();
    renderApp(`/lessons/${course.id}`);
    await finish(user);
    await screen.findByText('Маша · вт, пт · завершено');
    await resume(user);

    await expectRows(NEXT, ['Пт, 25 декабря', 'Вт, 29 декабря', 'Пт, 1 января', 'Добавить урок']);
    await expectVersions(['2026-12-15: 2,5']);
  });

  it('the day after leaves no day without the schedule', async () => {
    const user = userEvent.setup();
    const course = seedFinished();
    vi.setSystemTime(new Date(2026, 11, 23, 12, 0));
    renderApp(`/lessons/${course.id}`);
    await resume(user);

    await expectRows(NEXT, ['Пт, 25 декабря', 'Вт, 29 декабря', 'Пт, 1 января', 'Добавить урок']);
    await expectVersions(['2026-12-15: 2,5', '2026-12-23: 2,5']);
  });

  it.each([
    ['that began before today, on the day before', '2026-12-21', ['2026-12-21–2026-12-24']],
    ['that begins today, which goes', TODAY, []],
  ])('ends a Break %s', async (_, from, left) => {
    const user = userEvent.setup();
    const course = seedFinished();
    syncServer.seed('course_break', [breakRow(course.id, from)]);
    renderApp(`/lessons/${course.id}`);
    await resume(user);

    await expectRows(NEXT, ['Пт, 25 декабря', 'Вт, 29 декабря', 'Пт, 1 января', 'Добавить урок']);
    await waitFor(() => {
      expect(
        syncServer
          .rows('course_break')
          .map(({ firstDay, lastDay }) => `${String(firstDay)}–${String(lastDay)}`),
      ).toEqual(left);
    });
  });

  it('on the day it was finished leaves the Break it is in', async () => {
    const user = userEvent.setup();
    const course = seedSwimming({ finishedDay: TODAY });
    syncServer.seed('course_schedule', [scheduleRow(course.id, [], TOMORROW)]);
    syncServer.seed('course_break', [breakRow(course.id, '2026-12-21', '2026-12-31')]);
    renderApp(`/lessons/${course.id}`);
    await resume(user);

    await expectRows(NEXT, ['Пт, 1 января', 'Вт, 5 января', 'Пт, 8 января', 'Добавить урок']);
    expect(syncServer.operations('course_break')).toEqual([]);
  });

  it('brings back nothing the other Member wrote for days after the last one before they knew', async () => {
    const user = userEvent.setup();
    const course = seedFinished();
    const heldEarlier = changeRow(course.id, '2026-12-25', { day: '2026-12-21' });
    const movedPast = changeRow(course.id, '2026-12-18', { day: '2027-01-15' });
    // Their schedules: one has applied by now, one is still to come.
    syncServer.seed('course_schedule', [
      scheduleRow(course.id, [1], '2026-12-28'),
      scheduleRow(course.id, [3], '2027-01-20'),
    ]);
    syncServer.seed('lesson_change', [
      heldEarlier,
      movedPast,
      addedLessonRow(course.id, '2026-12-30'),
      addedLessonRow(course.id, '2027-01-11'),
      changeRow(course.id, '2027-01-12'),
    ]);
    vi.setSystemTime(new Date(2027, 0, 8, 12, 0));
    renderApp(`/lessons/${course.id}`);
    // The 15th, the 22nd and the one held on the 21st.
    await expectLeft('5');
    await expectRows(NEXT, []);
    await resume(user);

    await expectRows(NEXT, ['Пт, 8 января', 'Вт, 12 января', 'Пт, 15 января', 'Добавить урок']);
    await expectRows(HISTORY, [
      'Вт, 22 декабря 2026 | −1',
      'Пн, 21 декабря 2026 | Перенесён с пт, 25 декабря | −1',
      'Пт, 18 декабря 2026 | отменён',
      'Вт, 15 декабря 2026 | −1',
    ]);
    await expectLeft('5');
    await expectVersions(['2026-12-15: 2,5', '2026-12-23: ', '2027-01-08: 2,5']);
    await waitFor(() => {
      expect(
        syncServer
          .rows('lesson_change')
          .map(({ id }) => id)
          .sort(),
      ).toEqual([heldEarlier.id, movedPast.id].sort());
    });
    // The server takes a version that has applied only as of a day before it: the last one.
    expect(
      syncServer.operations('course_schedule').map(({ op, fields }) => [op, fields?.changedOn]),
    ).toEqual([
      ['delete', '2026-12-22'],
      ['delete', '2026-12-22'],
      ['upsert', '2027-01-08'],
    ]);
  });

  it('empties the days between when the other Member’s schedule began on the first of them', async () => {
    const user = userEvent.setup();
    const course = seedSwimming({ finishedDay: '2026-12-22' });
    syncServer.seed('course_schedule', [scheduleRow(course.id, [4], '2026-12-23')]);
    renderApp(`/lessons/${course.id}`);
    await expectLeft('5');
    await resume(user);

    await expectRows(NEXT, ['Пт, 25 декабря', 'Вт, 29 декабря', 'Пт, 1 января', 'Добавить урок']);
    await expectLeft('5');
    await expectVersions(['2026-12-15: 2,5', '2026-12-23: ', '2026-12-25: 2,5']);
  });

  it('keeps a Break still to come', async () => {
    const user = userEvent.setup();
    const course = seedFinished();
    syncServer.seed('course_break', [breakRow(course.id, '2027-01-01', '2027-01-10')]);
    renderApp(`/lessons/${course.id}`);
    await resume(user);

    await expectRows(NEXT, ['Пт, 25 декабря', 'Вт, 29 декабря', 'Вт, 12 января', 'Добавить урок']);
  });
});

describe('«Завершённые»', () => {
  it('ends the list with their number, and opens them by person, the count and debt shown', async () => {
    const user = userEvent.setup();
    seedCourse('Английский', { weekdays: [3] });
    seedFinished({ alreadyPaid: 9 });
    seedFinished({ name: 'Керамика', childId: null, memberId: anna.id, alreadyPaid: 2 });
    seedCourse('Шахматы', { childId: petya.id, finishedDay: '2026-12-20' });
    const app = renderApp('/lessons');
    await expectLinks(['Английскийсрдолг 4', 'Завершённые3']);

    await user.click(screen.getByRole('link', { name: /^Завершённые/ }));
    expect(
      await screen.findByRole('heading', { level: 1, name: 'Завершённые' }),
    ).toBeInTheDocument();
    expect(app.location()).toBe('/lessons/finished');
    await expectLinks([
      'Плаваниевт, пт6 уроков',
      'Шахматыбез расписания0 уроков',
      'Керамикавт, птдолг 1',
    ]);
    expect(
      screen.getAllByRole('heading', { level: 2 }).map((header) => header.textContent),
    ).toEqual(['Маша', 'Петя', 'Мои']);

    await user.click(screen.getByRole('link', { name: /^Плавание/ }));
    await screen.findByText('Маша · вт, пт · завершено');
    await user.click(within(screen.getByRole('banner')).getByRole('link', { name: 'Завершённые' }));
    expect(app.location()).toBe('/lessons/finished');
    await user.click(within(screen.getByRole('banner')).getByRole('link', { name: 'Занятия' }));
    expect(app.location()).toBe('/lessons');
  });

  it('isn’t there without any; stands alone when all are finished', async () => {
    const course = seedSwimming();
    renderApp('/lessons');
    await expectLinks(['Плаваниевт, пт5 уроков']);

    syncServer.change('course', course.id, { finishedDay: TODAY });
    await announceChanges();
    await expectLinks(['Завершённые1']);
    expect(screen.queryByText(/^Здесь будет видно/)).not.toBeInTheDocument();
  });

  it('says there are none once the last is resumed, not before the first pull', async () => {
    const course = seedFinished();
    const release = syncServer.holdPulls();
    renderApp('/lessons/finished');
    await loadingUnder('Завершённые');
    release();
    await expectLinks(['Плаваниевт, пт5 уроков']);

    syncServer.change('course', course.id, { finishedDay: null });
    await announceChanges();
    expect(await screen.findByText('Завершённых занятий нет.')).toBeInTheDocument();
  });

  it('shows no Break of theirs', async () => {
    const course = seedFinished();
    syncServer.seed('course_break', [breakRow(course.id, '2026-12-20')]);
    renderApp('/lessons/finished');

    await expectLinks(['Плаваниевт, пт6 уроков']);
  });
});

it('a Lesson of a finished Course is moved no later than its last day', async () => {
  const user = userEvent.setup();
  const course = seedFinished();
  renderApp(`/lessons/${course.id}`);
  const section = await screen.findByRole('region', { name: HISTORY });
  await user.click(await within(section).findByRole('button', { name: /^Пт, 18 декабря/ }));
  const sheet = within(await screen.findByRole('dialog', { name: 'Пт, 18 декабря' }));
  await user.click(sheet.getByRole('radio', { name: 'Перенести' }));
  await user.type(sheet.getByLabelText('Новая дата'), '2026-12-23');
  await press(user, sheet, 'Готово');
  expect(sheet.getByLabelText('Новая дата')).toHaveAccessibleDescription(
    'Дата — от первого дня занятия до дня, когда его завершили',
  );

  await user.clear(sheet.getByLabelText('Новая дата'));
  await user.type(sheet.getByLabelText('Новая дата'), '2026-12-21');
  await press(user, sheet, 'Готово');
  await expectRows(HISTORY, [
    'Вт, 22 декабря | −1',
    'Пн, 21 декабря | Перенесён с пт, 18 декабря | −1',
    'Вт, 15 декабря | −1',
  ]);
});

describe('A sheet open while the other Member finishes the Course says so of a later day', () => {
  const FINISHED = 'Дата — от первого дня занятия до дня, когда его завершили';

  it.each([
    ['«Добавить урок»', 'Добавить урок', 'Дата'],
    ['«Перерыв»', /^Перерыв/, 'Первый день'],
  ])('%s', async (_, row, field) => {
    const user = userEvent.setup();
    const course = seedSwimming();
    renderApp(`/lessons/${course.id}`);
    await user.click(await screen.findByRole('button', { name: row }));
    const sheet = within(await screen.findByRole('dialog'));

    syncServer.change('course', course.id, { finishedDay: '2026-12-24' });
    await announceChanges();
    // Behind the open sheet, so by its text alone.
    expect(await screen.findByText('Маша · вт, пт · завершено')).toBeInTheDocument();
    await press(user, sheet, 'Готово');

    expect(sheet.getByLabelText(field)).toHaveValue(TODAY);
    expect(sheet.getByLabelText(field)).toHaveAccessibleDescription(FINISHED);
  });
});
