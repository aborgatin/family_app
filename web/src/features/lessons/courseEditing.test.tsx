import { fireEvent, screen, waitFor, within } from '@testing-library/react';
import userEvent, { type UserEvent } from '@testing-library/user-event';
import { describe, expect, it, vi } from 'vitest';
import { nameBasedId } from '@/shared/sync';
import { localStore } from '@/shared/sync/localStore';
import {
  courseRow,
  expectLeft,
  expectRows,
  HISTORY,
  NEXT,
  paymentRow,
  scheduleRow,
  seedCourse,
  setUpLessonsTests,
} from '@/test/lessons';
import { listIconOf } from '@/test/listIcon';
import { renderApp } from '@/test/renderApp';
import { sheetClosed } from '@/test/sheet';
import { announceChanges, reconnect, syncServer } from '@/test/syncServer';

// «Изменить» on a Course's screen: its fields, a new schedule from a chosen day, and deleting it
// (spec #330, ticket #336). Which schedule versions a change writes and deletes (`scheduleChange`)
// is tested here, through the form; which one is in force on a day: courseLessons.test.ts.

const TODAY = '2026-12-25';

setUpLessonsTests();

const NOT_FROM_TODAY = 'Дата — не раньше сегодняшней и не позже чем через год';

/** Маша's «Плавание» on Tuesdays since 1 December, 10 Lessons paid for: 1, 8, 15 and 22 are over. */
function seedSwimming(fields: Record<string, unknown> = {}) {
  return seedCourse('Плавание', { alreadyPaid: 10, weekdays: [2], ...fields });
}

/** Opens the form with «Изменить» in the nav bar. */
async function openForm(user: UserEvent) {
  await user.click(await screen.findByRole('button', { name: 'Изменить' }));
  return within(await screen.findByRole('dialog', { name: 'Занятие' }));
}
type Form = Awaited<ReturnType<typeof openForm>>;

const appliesFrom = (form: Form) => form.queryByLabelText('Действует с');
const done = (form: Form) => form.getByRole('button', { name: 'Готово' });
const day = (form: Form, name: string) => form.getByRole('button', { name });

function setAppliesFrom(form: Form, value: string) {
  fireEvent.change(form.getByLabelText('Действует с'), { target: { value } });
}

const PAST = [
  'Вт, 22 декабря | −1',
  'Вт, 15 декабря | −1',
  'Вт, 8 декабря | −1',
  'Вт, 1 декабря | −1',
];

describe('«Изменить»', () => {
  it('opens the form filled in, without the person and what was already paid', async () => {
    const user = userEvent.setup();
    const course = seedSwimming({
      icon: 'music',
      iconColor: 'green',
      packageLessons: 4,
      packageSum: 12500.5,
      packageCurrency: 'RUB',
      dueAt: 'LAST_PAID',
    });
    renderApp(`/lessons/${course.id}`);
    const form = await openForm(user);

    expect(form.getByRole('textbox', { name: 'Название' })).toHaveValue('Плавание');
    expect(listIconOf(form.getByRole('button', { name: 'Иконка' }))).toBe('music/green');
    expect(
      form.getAllByRole('button', { pressed: true }).map((button) => button.textContent),
    ).toEqual(['Вт']);
    expect(
      within(form.getByRole('group', { name: 'За сколько уроков' })).getByRole('status'),
    ).toHaveTextContent(/^4$/);
    expect(form.getByRole('textbox', { name: 'Сумма' })).toHaveDisplayValue(/^12\s500,5$/);
    expect(form.getByRole('combobox', { name: 'Валюта' })).toHaveDisplayValue('₽');
    expect(form.getByRole('combobox', { name: 'Напоминать' })).toHaveDisplayValue(
      'на последнем оплаченном',
    );
    expect(form.queryByText('Кто занимается')).not.toBeInTheDocument();
    expect(form.queryByText('Уже оплачено уроков')).not.toBeInTheDocument();
    expect(appliesFrom(form)).not.toBeInTheDocument();
  });

  it('saves every field', async () => {
    const user = userEvent.setup();
    const course = seedSwimming({ packageSum: 120 });
    renderApp(`/lessons/${course.id}`);
    const form = await openForm(user);

    const name = form.getByRole('textbox', { name: 'Название' });
    await user.clear(name);
    await user.type(name, ' Бассейн ');
    await user.click(form.getByRole('button', { name: 'Иконка' }));
    const icons = within(await screen.findByRole('dialog', { name: 'Иконка' }));
    await user.click(icons.getByRole('radio', { name: 'Зелёный' }));
    await user.click(icons.getByRole('radio', { name: 'Музыка' }));
    await user.click(icons.getByRole('button', { name: 'Готово' }));
    await user.click(await form.findByRole('button', { name: 'Больше уроков' }));
    await user.selectOptions(form.getByRole('combobox', { name: 'Валюта' }), '₽');
    await user.clear(form.getByRole('textbox', { name: 'Сумма' }));
    await user.selectOptions(
      form.getByRole('combobox', { name: 'Напоминать' }),
      'на последнем оплаченном',
    );
    await user.click(done(form));

    expect(await screen.findByRole('heading', { level: 1, name: 'Бассейн' })).toBeInTheDocument();
    await sheetClosed();
    await waitFor(() => {
      expect(syncServer.operations('course').map(({ fields }) => fields)).toEqual([
        {
          name: 'Бассейн',
          icon: 'music',
          iconColor: 'green',
          packageLessons: 9,
          packageSum: null,
          packageCurrency: 'RUB',
          dueAt: 'LAST_PAID',
        },
      ]);
    });
    expect(syncServer.operations('course_schedule')).toEqual([]);
  });

  it('sends only what was changed here: the other Member’s change made meanwhile stays', async () => {
    const user = userEvent.setup();
    const course = seedSwimming();
    renderApp(`/lessons/${course.id}`);
    const form = await openForm(user);
    syncServer.change('course', course.id, { packageLessons: 12, name: 'Бассейн' });
    await announceChanges();
    expect(
      await screen.findByRole('heading', { level: 1, name: 'Бассейн', hidden: true }),
    ).toBeInTheDocument();

    await user.type(form.getByRole('textbox', { name: 'Сумма' }), '99,5');
    await user.click(done(form));

    await sheetClosed();
    await waitFor(() => {
      expect(syncServer.rows('course')).toMatchObject([
        { name: 'Бассейн', packageLessons: 12, packageSum: 99.5 },
      ]);
    });
  });

  it('checks the name and the sum as «Новое занятие» does', async () => {
    const user = userEvent.setup();
    const course = seedSwimming();
    renderApp(`/lessons/${course.id}`);
    const form = await openForm(user);
    await user.clear(form.getByRole('textbox', { name: 'Название' }));
    await user.type(form.getByRole('textbox', { name: 'Сумма' }), '0');
    await user.click(done(form));

    expect(form.getByRole('textbox', { name: 'Название' })).toHaveAccessibleDescription(
      'Заполните это поле',
    );
    expect(form.getByRole('textbox', { name: 'Сумма' })).toBeInvalid();
    expect(syncServer.operations('course')).toEqual([]);
  });
});

describe('A changed schedule', () => {
  it('applies from today by default; the days before keep theirs, and so does the count', async () => {
    const user = userEvent.setup();
    const course = seedSwimming();
    renderApp(`/lessons/${course.id}`);
    await screen.findByText('Маша · вт');
    await expectRows(HISTORY, PAST);
    const form = await openForm(user);

    await user.click(day(form, 'Пятница'));
    expect(appliesFrom(form)).toHaveValue(TODAY);
    await user.click(day(form, 'Вторник'));
    await user.click(done(form));

    expect(await screen.findByText('Маша · пт')).toBeInTheDocument();
    await expectRows(NEXT, ['Пт, 25 декабря', 'Пт, 1 января', 'Пт, 8 января', 'Добавить урок']);
    await expectRows(HISTORY, PAST);
    await expectLeft('6');
    await waitFor(() => {
      expect(syncServer.operations('course_schedule')).toEqual([
        {
          table: 'course_schedule',
          id: nameBasedId(course.id, TODAY),
          op: 'upsert',
          fields: { courseId: course.id, appliesFrom: TODAY, weekdays: [5], changedOn: TODAY },
        },
      ]);
    });
    expect(syncServer.rows('course_schedule')).toHaveLength(2);
    expect(syncServer.operations('course')).toEqual([]);
  });

  it('may apply from a later day, up to a year ahead', async () => {
    const user = userEvent.setup();
    const course = seedSwimming();
    renderApp(`/lessons/${course.id}`);
    let form = await openForm(user);
    await user.click(day(form, 'Пятница'));
    setAppliesFrom(form, '2027-01-01');
    await user.click(done(form));

    await sheetClosed();
    await expectRows(NEXT, ['Вт, 29 декабря', 'Пт, 1 января', 'Вт, 5 января', 'Добавить урок']);
    expect(screen.getByText('Маша · вт')).toBeInTheDocument();
    await expectLeft('6');

    form = await openForm(user);
    await user.click(day(form, 'Среда'));
    for (const wrong of ['2026-12-24', '2027-12-26']) {
      setAppliesFrom(form, wrong);
      await user.click(done(form));
      expect(form.getByLabelText('Действует с')).toHaveAccessibleDescription(NOT_FROM_TODAY);
    }
    setAppliesFrom(form, '');
    await user.click(done(form));
    expect(form.getByLabelText('Действует с')).toHaveAccessibleDescription('Заполните это поле');
    setAppliesFrom(form, '2027-12-25');
    await user.click(done(form));
    await sheetClosed();
    await waitFor(() => {
      expect(syncServer.rows('course_schedule').map((version) => version.appliesFrom)).toEqual([
        '2026-12-01',
        '2027-12-25',
      ]);
    });
  });

  it('applies from the first day at the earliest, of a Course from a device a day ahead', async () => {
    const user = userEvent.setup();
    const course = seedSwimming({ firstDay: '2026-12-26' });
    renderApp(`/lessons/${course.id}`);
    const form = await openForm(user);
    await user.click(day(form, 'Пятница'));

    setAppliesFrom(form, TODAY);
    await user.click(done(form));
    expect(form.getByLabelText('Действует с')).toHaveAccessibleDescription(NOT_FROM_TODAY);
    setAppliesFrom(form, '2026-12-26');
    await user.click(done(form));

    await sheetClosed();
    await waitFor(() => {
      expect(syncServer.rows('course_schedule')).toMatchObject([
        { appliesFrom: '2026-12-26', weekdays: [2, 5] },
      ]);
    });
  });

  it('saved after midnight applies from the new day unless one was chosen', async () => {
    const user = userEvent.setup();
    const course = seedSwimming();
    renderApp(`/lessons/${course.id}`);
    const form = await openForm(user);
    await user.click(day(form, 'Пятница'));
    vi.setSystemTime(new Date(2026, 11, 26, 0, 1));
    await user.click(done(form));

    await sheetClosed();
    await waitFor(() => {
      expect(syncServer.operations('course_schedule')).toMatchObject([
        { fields: { appliesFrom: '2026-12-26', changedOn: '2026-12-26' } },
      ]);
    });
  });

  it('replaces the one that applies from the same day', async () => {
    const user = userEvent.setup();
    const course = seedSwimming();
    renderApp(`/lessons/${course.id}`);
    for (const name of ['Пятница', 'Суббота']) {
      const form = await openForm(user);
      await user.click(day(form, name));
      await user.click(done(form));
      await sheetClosed();
    }

    expect(await screen.findByText('Маша · вт, пт, сб')).toBeInTheDocument();
    await waitFor(() => {
      expect(syncServer.rows('course_schedule')).toMatchObject([
        { appliesFrom: '2026-12-01', weekdays: [2] },
        { appliesFrom: TODAY, weekdays: [2, 5, 6] },
      ]);
    });
    // Said each time, however late the push: the server needs it to take the day.
    expect(syncServer.operations('course_schedule').map(({ fields }) => fields?.changedOn)).toEqual(
      [TODAY, TODAY],
    );
  });

  it('put back as it was asks for no day and saves nothing', async () => {
    const user = userEvent.setup();
    const course = seedSwimming();
    renderApp(`/lessons/${course.id}`);
    const form = await openForm(user);
    await user.click(day(form, 'Пятница'));
    await user.click(day(form, 'Пятница'));
    expect(appliesFrom(form)).not.toBeInTheDocument();
    await user.type(form.getByRole('textbox', { name: 'Название' }), ' 2');
    await user.click(done(form));

    await sheetClosed();
    await waitFor(() => {
      expect(syncServer.operations('course')).toHaveLength(1);
    });
    expect(syncServer.operations('course_schedule')).toEqual([]);
  });
});

describe('A schedule change still to come', () => {
  const NEW_YEAR = '2027-01-01';

  /** «Плавание», on Tuesdays, with these versions still to come. */
  function seedChanging(...versions: [day: string, weekdays: number[]][]) {
    const course = seedSwimming();
    syncServer.seed(
      'course_schedule',
      versions.map(([from, weekdays]) => scheduleRow(course.id, weekdays, from)),
    );
    return course;
  }

  /** The Course's versions on the server, by day: «2026-12-01: 2». */
  async function expectVersions(expected: string[]) {
    await waitFor(() => {
      expect(
        syncServer
          .rows('course_schedule')
          .map(({ appliesFrom: from, weekdays }) => `${String(from)}: ${String(weekdays)}`)
          .sort(),
      ).toEqual(expected);
    });
  }

  const chosenDays = (form: Form) =>
    form.getAllByRole('button', { pressed: true }).map((button) => button.textContent);

  it('is shown at once with its day; left as it is, nothing of it is saved', async () => {
    const user = userEvent.setup();
    const course = seedChanging([NEW_YEAR, [3, 5]]);
    renderApp(`/lessons/${course.id}`);
    expect(await screen.findByText('Маша · вт')).toBeInTheDocument();
    const form = await openForm(user);

    expect(chosenDays(form)).toEqual(['Ср', 'Пт']);
    expect(appliesFrom(form)).toHaveValue(NEW_YEAR);
    await user.type(form.getByRole('textbox', { name: 'Название' }), ' 2');
    await user.click(done(form));

    await sheetClosed();
    await waitFor(() => {
      expect(syncServer.operations('course')).toHaveLength(1);
    });
    expect(syncServer.operations('course_schedule')).toEqual([]);
  });

  it('gets other weekdays on its day', async () => {
    const user = userEvent.setup();
    const course = seedChanging([NEW_YEAR, [5]]);
    renderApp(`/lessons/${course.id}`);
    const form = await openForm(user);
    await user.click(day(form, 'Суббота'));
    await user.click(done(form));

    await expectVersions(['2026-12-01: 2', '2027-01-01: 5,6']);
  });

  it.each([
    ['later', '2027-01-08', ['Вт, 29 декабря', 'Вт, 5 января', 'Пт, 8 января']],
    ['nearer', '2026-12-27', ['Пт, 1 января', 'Пт, 8 января', 'Пт, 15 января']],
  ])('moves to a %s day', async (_, to, next) => {
    const user = userEvent.setup();
    const course = seedChanging([NEW_YEAR, [5]]);
    renderApp(`/lessons/${course.id}`);
    const form = await openForm(user);
    setAppliesFrom(form, to);
    await user.click(done(form));

    await sheetClosed();
    await expectRows(NEXT, [...next, 'Добавить урок']);
    await expectVersions(['2026-12-01: 2', `${to}: 5`]);
  });

  it('goes once the weekdays in force today are chosen again, which ask for no day', async () => {
    const user = userEvent.setup();
    const course = seedChanging([NEW_YEAR, [5]]);
    renderApp(`/lessons/${course.id}`);
    let form = await openForm(user);
    await user.click(day(form, 'Пятница'));
    await user.click(day(form, 'Вторник'));
    expect(appliesFrom(form)).not.toBeInTheDocument();
    await user.click(done(form));

    await sheetClosed();
    await expectRows(NEXT, ['Вт, 29 декабря', 'Вт, 5 января', 'Вт, 12 января', 'Добавить урок']);
    await expectVersions(['2026-12-01: 2']);
    expect(syncServer.operations('course_schedule')).toEqual([
      {
        table: 'course_schedule',
        id: nameBasedId(course.id, NEW_YEAR),
        op: 'delete',
        fields: { changedOn: TODAY },
      },
    ]);

    // Saved again from the same day, it is back.
    form = await openForm(user);
    await user.click(day(form, 'Пятница'));
    setAppliesFrom(form, NEW_YEAR);
    await user.click(done(form));
    await expectVersions(['2026-12-01: 2', '2027-01-01: 2,5']);
  });

  it('is replaced by a schedule from an earlier day, the versions that applied stay', async () => {
    const user = userEvent.setup();
    // Two still to come: made on two devices offline.
    const course = seedChanging(['2026-12-15', [4]], [NEW_YEAR, [5]], ['2027-01-11', [6]]);
    renderApp(`/lessons/${course.id}`);
    const form = await openForm(user);
    expect(chosenDays(form)).toEqual(['Сб']);
    await user.click(day(form, 'Воскресенье'));
    setAppliesFrom(form, TODAY);
    await user.click(done(form));

    await expectVersions(['2026-12-01: 2', '2026-12-15: 4', '2026-12-25: 6,7']);
  });

  it('of two, both go once the weekdays in force today are chosen again, those that applied stay', async () => {
    const user = userEvent.setup();
    const course = seedChanging(['2026-12-15', [4]], [NEW_YEAR, [5]], ['2027-01-11', [6]]);
    renderApp(`/lessons/${course.id}`);
    const form = await openForm(user);
    await user.click(day(form, 'Суббота'));
    await user.click(day(form, 'Четверг'));
    await user.click(done(form));

    await expectVersions(['2026-12-01: 2', '2026-12-15: 4']);
  });

  it('that applied at midnight, the form open, stays', async () => {
    const user = userEvent.setup();
    const course = seedChanging(['2026-12-26', [5]]);
    renderApp(`/lessons/${course.id}`);
    const form = await openForm(user);
    vi.setSystemTime(new Date(2026, 11, 26, 0, 1));
    await user.click(day(form, 'Суббота'));
    setAppliesFrom(form, NEW_YEAR);
    await user.click(done(form));

    await expectVersions(['2026-12-01: 2', '2026-12-26: 5', '2027-01-01: 5,6']);
  });

  it('is undone offline, at once, and stays undone however late it is sent', async () => {
    const user = userEvent.setup();
    const course = seedChanging([NEW_YEAR, [5]]);
    const first = renderApp(`/lessons/${course.id}`);
    await screen.findByText('Маша · вт');
    syncServer.goOffline();
    const form = await openForm(user);
    await user.click(day(form, 'Пятница'));
    await user.click(day(form, 'Вторник'));
    await user.click(done(form));
    await expectRows(NEXT, ['Вт, 29 декабря', 'Вт, 5 января', 'Вт, 12 января', 'Добавить урок']);
    first.unmount();

    vi.setSystemTime(new Date(2027, 0, 3, 12, 0));
    renderApp(`/lessons/${course.id}`, { offline: true });
    expect(await screen.findByText('Маша · вт')).toBeInTheDocument();
    reconnect();
    await expectVersions(['2026-12-01: 2']);
    expect(syncServer.operations('course_schedule')).toMatchObject([
      { op: 'delete', fields: { changedOn: TODAY } },
    ]);
  });

  it('undone by the other Member goes from the open screen', async () => {
    const course = seedChanging([NEW_YEAR, [5]]);
    renderApp(`/lessons/${course.id}`);
    await screen.findByText('Маша · вт');
    await expectRows(NEXT, ['Вт, 29 декабря', 'Пт, 1 января', 'Пт, 8 января', 'Добавить урок']);

    syncServer.change('course_schedule', nameBasedId(course.id, NEW_YEAR), 'deleted');
    await announceChanges();

    await expectRows(NEXT, ['Вт, 29 декабря', 'Вт, 5 января', 'Вт, 12 января', 'Добавить урок']);
  });
});

describe('«Удалить занятие»', () => {
  const question = async (user: UserEvent) => {
    const form = await openForm(user);
    await user.click(form.getByRole('button', { name: 'Удалить занятие' }));
    return within(await screen.findByRole('dialog', { name: 'Удалить «Плавание»?' }));
  };

  it('asks first, then deletes everything of the Course and goes back to the list', async () => {
    const user = userEvent.setup();
    const course = seedSwimming();
    const chess = courseRow('Шахматы');
    syncServer.seed('course', [chess]);
    syncServer.seed('course_schedule', [scheduleRow(chess.id, [6])]);
    syncServer.seed('course_payment', [
      paymentRow(course.id, 8, TODAY),
      paymentRow(chess.id, 8, TODAY),
    ]);
    const app = renderApp(`/lessons/${course.id}`);

    const asked = await question(user);
    expect(asked.getByText('История уроков и оплат тоже удалится.')).toBeInTheDocument();
    expect(syncServer.operations('course')).toEqual([]);
    await user.click(asked.getByRole('button', { name: 'Удалить' }));

    expect(await screen.findByRole('link', { name: /^Шахматы/ })).toBeInTheDocument();
    expect(app.location()).toBe('/lessons');
    await waitFor(() => {
      expect(screen.queryByRole('link', { name: /^Плавание/ })).not.toBeInTheDocument();
    });
    await waitFor(() => {
      expect(syncServer.rows('course')).toMatchObject([{ id: chess.id }]);
    });
    expect(syncServer.rows('course_schedule')).toMatchObject([{ courseId: chess.id }]);
    expect(syncServer.rows('course_payment')).toMatchObject([{ courseId: chess.id }]);
  });

  it('keeps the Course when not confirmed', async () => {
    const user = userEvent.setup();
    const course = seedSwimming();
    const app = renderApp(`/lessons/${course.id}`);
    await user.click((await question(user)).getByRole('button', { name: 'Отменить' }));

    expect(await screen.findByRole('dialog', { name: 'Занятие' })).toBeInTheDocument();
    expect(app.location()).toBe(`/lessons/${course.id}`);
    expect(syncServer.operations('course')).toEqual([]);
  });
});

describe('Offline', () => {
  it('a Course is changed at once and across a restart, sent on reconnecting', async () => {
    const user = userEvent.setup();
    const course = seedSwimming();
    const first = renderApp(`/lessons/${course.id}`);
    await screen.findByText('Маша · вт');
    syncServer.goOffline();
    const form = await openForm(user);
    await user.type(form.getByRole('textbox', { name: 'Название' }), ' 2');
    await user.click(day(form, 'Пятница'));
    await user.click(done(form));
    expect(await screen.findByText('Маша · вт, пт')).toBeInTheDocument();
    first.unmount();

    // Three days later, still from the day it was made on.
    vi.setSystemTime(new Date(2026, 11, 28, 12, 0));
    renderApp(`/lessons/${course.id}`, { offline: true });
    expect(await screen.findByRole('heading', { level: 1, name: 'Плавание 2' })).toBeVisible();
    await expectRows(HISTORY, ['Пт, 25 декабря | −1', ...PAST]);
    reconnect();
    await waitFor(() => {
      expect(syncServer.rows('course')).toMatchObject([{ name: 'Плавание 2' }]);
    });
    await waitFor(() => {
      expect(syncServer.operations('course_schedule')).toMatchObject([
        { fields: { appliesFrom: TODAY, changedOn: TODAY, weekdays: [2, 5] } },
      ]);
    });
  });

  it('a Course is deleted at once; its schedule and Payments leave the device on reconnecting', async () => {
    const user = userEvent.setup();
    const course = seedSwimming();
    syncServer.seed('course_payment', [paymentRow(course.id, 8, TODAY)]);
    const app = renderApp(`/lessons/${course.id}`);
    await screen.findByText('Маша · вт');
    syncServer.goOffline();
    const form = await openForm(user);
    await user.click(form.getByRole('button', { name: 'Удалить занятие' }));
    await user.click(await screen.findByRole('button', { name: 'Удалить' }));

    expect(await screen.findByText(/^Здесь будет видно/)).toBeInTheDocument();
    expect(app.location()).toBe('/lessons');
    expect(syncServer.rows('course')).toHaveLength(1);
    reconnect();
    await waitFor(() => {
      expect(syncServer.rows('course')).toEqual([]);
    });
    // No screen can show them without their Course, so the store itself is asked.
    await waitFor(async () => {
      expect(await localStore.rows('course_schedule').count()).toBe(0);
      expect(await localStore.rows('course_payment').count()).toBe(0);
    });
  });
});

it('the other Member’s change of a Child’s Course shows on the open screen', async () => {
  const course = seedSwimming();
  renderApp(`/lessons/${course.id}`);
  await screen.findByText('Маша · вт');

  syncServer.change('course', course.id, { name: 'Бассейн' });
  syncServer.seed('course_schedule', [scheduleRow(course.id, [4], TODAY)]);
  await announceChanges();

  expect(await screen.findByRole('heading', { level: 1, name: 'Бассейн' })).toBeInTheDocument();
  expect(await screen.findByText('Маша · чт')).toBeInTheDocument();
});
