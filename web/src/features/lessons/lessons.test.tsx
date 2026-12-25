import { screen, waitFor, within } from '@testing-library/react';
import userEvent, { type UserEvent } from '@testing-library/user-event';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import {
  anna,
  boris,
  masha,
  membersHandler,
  moduleChoiceRow,
  petya,
  sessionHandler,
  UUID_V4,
} from '@/test/fixtures';
import { moduleLabels, moduleTile } from '@/test/home';
import { courseRow, scheduleRow } from '@/test/lessons';
import { listIconOf } from '@/test/listIcon';
import { upgradeStoreFrom } from '@/test/olderStore';
import { renderApp } from '@/test/renderApp';
import { server } from '@/test/server';
import { announceChanges, reconnect, syncServer } from '@/test/syncServer';
import { nameBasedId } from '@/shared/sync';

// «Занятия» (spec #330, ticket #332): the tile on Home, the list `/lessons`, «Новое занятие» and a
// Course's screen `/lessons/:courseId`. The count of paid Lessons comes with a later ticket.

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

const EMPTY = 'Здесь будет видно, сколько оплаченных уроков осталось.';
const NOT_FOUND = 'Такого занятия нет: возможно, его удалили.';

/** The list, top to bottom: each group's header, then its rows as «name | weekdays». */
function shownCourses(): string[] {
  return within(screen.getByRole('main'))
    .queryAllByRole('region')
    .flatMap((group) => [
      within(group).getByRole('heading', { level: 2 }).textContent,
      ...within(group)
        .getAllByRole('link')
        .map((row) => {
          const [, text] = row.children;
          return Array.from(text?.children ?? [], (line) => line.textContent).join(' | ');
        }),
    ]);
}

async function expectCourses(expected: string[]) {
  await waitFor(() => {
    expect(shownCourses()).toEqual(expected);
  });
}

/** Waits until the screen with this title waits for the held pull (the app's own start is over). */
async function loadingUnder(title: string) {
  await screen.findByRole('heading', { level: 1, name: title });
  await waitFor(() => {
    expect(syncServer.pulls).toHaveLength(1);
  });
  expect(await screen.findByText('Загрузка…')).toBeInTheDocument();
}

/** Opens «Новое занятие» with the «+» of the nav bar. */
async function openSheet(user: UserEvent) {
  await user.click(
    within(await screen.findByRole('banner')).getByRole('button', { name: 'Новое занятие' }),
  );
  return within(await screen.findByRole('dialog', { name: 'Новое занятие' }));
}
type Sheet = Awaited<ReturnType<typeof openSheet>>;

const name = (sheet: Sheet) => sheet.getByRole('textbox', { name: 'Название' });
const person = (sheet: Sheet) => sheet.getByRole('combobox', { name: 'Кто занимается' });
/** Chooses who is taught, once the Children are read from the local store. */
async function choosePerson(user: UserEvent, sheet: Sheet, who: string) {
  await user.selectOptions(
    person(sheet),
    await within(person(sheet)).findByRole('option', { name: who }),
  );
}
const done = (sheet: Sheet) => sheet.getByRole('button', { name: 'Готово' });
const stepper = (sheet: Sheet, label: string) => within(sheet.getByRole('group', { name: label }));

describe('The «Занятия» tile on Home', () => {
  it('stands after «Идеи», pink, and opens the list', async () => {
    const user = userEvent.setup();
    const app = renderApp('/');

    const tile = await moduleTile('Занятия');
    expect(await moduleLabels()).toEqual([
      'Списки',
      'Медкарта',
      'Цели',
      'Идеи',
      'Занятия',
      'Поездки',
    ]);
    expect(listIconOf(tile)).toBe('study/pink');

    await user.click(tile);
    expect(app.location()).toBe('/lessons');
    expect(await screen.findByRole('heading', { level: 1, name: 'Занятия' })).toBeInTheDocument();
  });

  it('leaves the Module choices a Member made as they are', async () => {
    syncServer.seed('module_choice', [
      moduleChoiceRow('ideas', { position: 1 }),
      moduleChoiceRow('trips', { position: 2 }),
      moduleChoiceRow('lists', { position: 3 }),
      moduleChoiceRow('medical', { shown: false, position: 4 }),
      moduleChoiceRow('goals', { position: 5 }),
    ]);
    renderApp('/');

    await waitFor(async () => {
      const labels = await moduleLabels();
      expect(labels).toContain('Занятия');
      expect(labels.filter((label) => label !== 'Занятия')).toEqual([
        'Идеи',
        'Поездки',
        'Списки',
        'Цели',
      ]);
    });
    expect(syncServer.operations('module_choice')).toEqual([]);
  });
});

describe('The list of Courses', () => {
  it('groups them by person: Children in Home’s order, then the Member’s own; by name', async () => {
    const swimming = courseRow('Плавание');
    const english = courseRow('Английский');
    const chess = courseRow('Шахматы', { childId: petya.id });
    const ceramics = courseRow('Керамика', { childId: null, memberId: anna.id });
    syncServer.seed('course', [ceramics, chess, swimming, english]);
    syncServer.seed('course_schedule', [
      scheduleRow(swimming.id, [2]),
      scheduleRow(english.id, [1, 3, 5]),
      scheduleRow(chess.id, [6]),
      scheduleRow(ceramics.id, []),
    ]);
    renderApp('/lessons');

    await expectCourses([
      'Маша',
      'Английский | пн, ср, пт',
      'Плавание | вт',
      'Петя',
      'Шахматы | сб',
      'Мои',
      'Керамика | без расписания',
    ]);
  });

  it('leaves out who has no Course', async () => {
    const chess = courseRow('Шахматы', { childId: petya.id });
    syncServer.seed('course', [chess]);
    syncServer.seed('course_schedule', [scheduleRow(chess.id, [6])]);
    renderApp('/lessons');

    await expectCourses(['Петя', 'Шахматы | сб']);
  });

  it('shows the icon of each, cuts a long name on its second line, and opens it', async () => {
    const user = userEvent.setup();
    const olympiad = courseRow('Подготовка к олимпиаде по математике', {
      icon: 'music',
      iconColor: 'green',
    });
    syncServer.seed('course', [olympiad]);
    const app = renderApp('/lessons');

    const row = await screen.findByRole('link', { name: /Подготовка/ });
    expect(listIconOf(row)).toBe('music/green');
    expect(screen.getByText('Подготовка к олимпиаде по математике')).toHaveClass('line-clamp-2');

    await user.click(row);
    expect(app.location()).toBe(`/lessons/${olympiad.id}`);
  });

  it('shows the schedule in force today, the next one from its day', async () => {
    vi.setSystemTime(new Date(2026, 11, 27, 23, 0));
    const swimming = courseRow('Плавание');
    syncServer.seed('course', [swimming]);
    syncServer.seed('course_schedule', [
      scheduleRow(swimming.id, [4], '2026-12-28'),
      scheduleRow(swimming.id, [2], '2026-12-10'),
      scheduleRow(swimming.id, [1]),
    ]);
    renderApp('/lessons');
    await expectCourses(['Маша', 'Плавание | вт']);

    vi.setSystemTime(new Date(2026, 11, 28, 8, 0));
    document.dispatchEvent(new Event('visibilitychange'));

    await expectCourses(['Маша', 'Плавание | чт']);
  });

  it('says what will be here while there is none, offering the first', async () => {
    const user = userEvent.setup();
    renderApp('/lessons');

    expect(await screen.findByText(EMPTY)).toBeInTheDocument();
    await user.click(
      within(screen.getByRole('main')).getByRole('button', { name: 'Новое занятие' }),
    );
    expect(await screen.findByRole('dialog', { name: 'Новое занятие' })).toBeInTheDocument();
  });

  it('doesn’t say there is none before the first pull', async () => {
    const release = syncServer.holdPulls();
    const swimming = courseRow('Плавание');
    syncServer.seed('course', [swimming]);
    renderApp('/lessons');

    await loadingUnder('Занятия');
    expect(screen.queryByText(EMPTY)).not.toBeInTheDocument();
    release();
    await expectCourses(['Маша', 'Плавание | без расписания']);
  });

  it('brings Courses to a device whose app was older than them', async () => {
    await upgradeStoreFrom(25, async (older) => {
      await older.table('child').put(masha);
      await older.table('meta').put({ key: 'version', value: 100 });
    });
    const swimming = courseRow('Плавание');
    syncServer.seed('course', [swimming]);
    syncServer.seed('course_schedule', [scheduleRow(swimming.id, [2])]);
    renderApp('/lessons');

    await expectCourses(['Маша', 'Плавание | вт']);
  });
});

describe('«Новое занятие»', () => {
  it('saves every field, with the schedule from today, and shows the Course', async () => {
    const user = userEvent.setup();
    renderApp('/lessons');
    const sheet = await openSheet(user);

    await user.type(name(sheet), ' Плавание ');
    await choosePerson(user, sheet, 'Маша');
    await user.click(sheet.getByRole('button', { name: 'Иконка' }));
    const icons = within(await screen.findByRole('dialog', { name: 'Иконка' }));
    await user.click(icons.getByRole('radio', { name: 'Зелёный' }));
    await user.click(icons.getByRole('radio', { name: 'Музыка' }));
    await user.click(icons.getByRole('button', { name: 'Готово' }));
    await user.click(await sheet.findByRole('button', { name: 'Пятница' }));
    await user.click(sheet.getByRole('button', { name: 'Вторник' }));
    await user.click(
      stepper(sheet, 'За сколько уроков').getByRole('button', { name: 'Больше уроков' }),
    );
    await user.type(sheet.getByRole('textbox', { name: 'Сумма' }), '12 500,5');
    await user.selectOptions(sheet.getByRole('combobox', { name: 'Валюта' }), '₽');
    const paid = stepper(sheet, 'Уже оплачено уроков');
    await user.click(paid.getByRole('button', { name: 'Меньше уроков' }));
    await user.click(paid.getByRole('button', { name: 'Меньше уроков' }));
    await user.selectOptions(
      sheet.getByRole('combobox', { name: 'Напоминать' }),
      'на последнем оплаченном',
    );
    await user.click(done(sheet));

    await expectCourses(['Маша', 'Плавание | вт, пт']);
    await waitFor(() => {
      expect(syncServer.operations('course_schedule')).toHaveLength(1);
    });
    const [course] = syncServer.operations('course');
    expect(course?.id).toMatch(UUID_V4);
    expect(course?.fields).toEqual({
      childId: masha.id,
      memberId: null,
      name: 'Плавание',
      icon: 'music',
      iconColor: 'green',
      packageLessons: 9,
      packageSum: 12500.5,
      packageCurrency: 'RUB',
      alreadyPaid: -2,
      firstDay: '2026-12-25',
      dueAt: 'LAST_PAID',
    });
    expect(syncServer.operations('course_schedule')[0]).toEqual({
      table: 'course_schedule',
      id: nameBasedId(course?.id ?? '', '2026-12-25'),
      op: 'upsert',
      fields: { courseId: course?.id, appliesFrom: '2026-12-25', weekdays: [2, 5] },
    });
  });

  it('starts from the defaults: only a name and a person are needed', async () => {
    const user = userEvent.setup();
    renderApp('/lessons');
    const sheet = await openSheet(user);

    expect(name(sheet)).toHaveValue('');
    expect(person(sheet)).toHaveDisplayValue('Выберите');
    expect(listIconOf(sheet.getByRole('button', { name: 'Иконка' }))).toBe('study/blue');
    expect(sheet.queryAllByRole('button', { pressed: true })).toEqual([]);
    expect(stepper(sheet, 'За сколько уроков').getByRole('status')).toHaveTextContent(/^8$/);
    expect(sheet.getByRole('textbox', { name: 'Сумма' })).toHaveValue('');
    expect(stepper(sheet, 'Уже оплачено уроков').getByRole('status')).toHaveTextContent(/^0$/);
    expect(sheet.getByRole('combobox', { name: 'Напоминать' })).toHaveDisplayValue(
      'на первом неоплаченном уроке',
    );

    await user.type(name(sheet), 'Керамика');
    await choosePerson(user, sheet, 'Анна');
    await user.click(done(sheet));

    await expectCourses(['Мои', 'Керамика | без расписания']);
    await waitFor(() => {
      expect(syncServer.operations('course')[0]?.fields).toEqual({
        childId: null,
        memberId: anna.id,
        name: 'Керамика',
        icon: 'study',
        iconColor: 'blue',
        packageLessons: 8,
        packageSum: null,
        packageCurrency: 'EUR',
        alreadyPaid: 0,
        firstDay: '2026-12-25',
        dueAt: 'FIRST_UNPAID',
      });
    });
    expect(syncServer.operations('course_schedule')[0]?.fields).toMatchObject({ weekdays: [] });
  });

  it('offers the Children, in Home’s order, and the Member, not the other one', async () => {
    const user = userEvent.setup();
    renderApp('/lessons');
    const sheet = await openSheet(user);

    await waitFor(() => {
      expect(
        within(person(sheet))
          .getAllByRole('option')
          .map((option) => option.textContent),
      ).toEqual(['Выберите', 'Маша', 'Петя', 'Анна']);
    });
  });

  it('isn’t saved without a name and a person', async () => {
    const user = userEvent.setup();
    renderApp('/lessons');
    const sheet = await openSheet(user);

    await user.type(name(sheet), '   ');
    await user.click(done(sheet));

    expect(name(sheet)).toBeInvalid();
    expect(name(sheet)).toHaveAccessibleDescription('Заполните это поле');
    expect(person(sheet)).toBeInvalid();
    expect(person(sheet)).toHaveAccessibleDescription('Выберите, кто занимается');
    expect(syncServer.operations('course')).toEqual([]);

    await user.type(name(sheet), 'Плавание');
    await choosePerson(user, sheet, 'Маша');
    await user.click(done(sheet));
    await expectCourses(['Маша', 'Плавание | без расписания']);
  });

  it.each(['0', '-5', '1000000,01', '10,005', 'сто'])(
    'doesn’t take the sum «%s»',
    async (typed) => {
      const user = userEvent.setup();
      renderApp('/lessons');
      const sheet = await openSheet(user);
      await user.type(name(sheet), 'Плавание');
      await choosePerson(user, sheet, 'Маша');
      const sum = sheet.getByRole('textbox', { name: 'Сумма' });
      await user.type(sum, typed);
      await user.click(done(sheet));

      expect(sum).toBeInvalid();
      expect(sum).toHaveAccessibleDescription(
        'Сумма — от 0,01 до 1 000 000, не больше двух знаков после запятой',
      );

      await user.clear(sum);
      await user.type(sum, '1 000 000');
      await user.click(done(sheet));
      await waitFor(() => {
        expect(syncServer.operations('course')[0]?.fields).toMatchObject({ packageSum: 1000000 });
      });
    },
  );

  it('drops what was filled in with «Отмена»', async () => {
    const user = userEvent.setup();
    renderApp('/lessons');
    const sheet = await openSheet(user);
    await user.type(name(sheet), 'Плавание');
    await user.click(sheet.getByRole('button', { name: 'Отмена' }));

    await waitFor(() => {
      expect(screen.queryByRole('dialog')).not.toBeInTheDocument();
    });
    expect(name(await openSheet(user))).toHaveValue('');
    expect(syncServer.operations('course')).toEqual([]);
  });

  it('works offline: kept across a restart with no connection, sent on reconnecting', async () => {
    const user = userEvent.setup();
    const first = renderApp('/lessons');
    await screen.findByText(EMPTY);
    syncServer.goOffline();
    const sheet = await openSheet(user);
    await user.type(name(sheet), 'Плавание');
    await choosePerson(user, sheet, 'Маша');
    await user.click(sheet.getByRole('button', { name: 'Вторник' }));
    await user.click(done(sheet));
    await expectCourses(['Маша', 'Плавание | вт']);
    first.unmount();

    renderApp('/lessons', { offline: true });
    await expectCourses(['Маша', 'Плавание | вт']);
    expect(syncServer.operations('course')).toEqual([]);

    reconnect();
    await waitFor(() => {
      expect(syncServer.rows('course')).toMatchObject([{ name: 'Плавание', childId: masha.id }]);
      expect(syncServer.rows('course_schedule')).toMatchObject([{ weekdays: [2] }]);
    });
    await expectCourses(['Маша', 'Плавание | вт']);
  });
});

describe('A Course', () => {
  it('is titled with its whole name, whose it is and its weekdays, back to the list', async () => {
    const user = userEvent.setup();
    const olympiad = courseRow('Подготовка к олимпиаде по математике');
    syncServer.seed('course', [olympiad]);
    syncServer.seed('course_schedule', [scheduleRow(olympiad.id, [1, 3, 5])]);
    const app = renderApp(`/lessons/${olympiad.id}`);

    expect(
      await screen.findByRole('heading', {
        level: 1,
        name: 'Подготовка к олимпиаде по математике',
      }),
    ).toBeInTheDocument();
    expect(await screen.findByText('Маша · пн, ср, пт')).toBeInTheDocument();

    await user.click(within(screen.getByRole('banner')).getByRole('link', { name: 'Занятия' }));
    expect(app.location()).toBe('/lessons');
  });

  it('of the Member’s own names no person', async () => {
    const own = { childId: null, memberId: anna.id };
    const ceramics = courseRow('Керамика', own);
    const english = courseRow('Английский', own);
    syncServer.seed('course', [ceramics, english]);
    syncServer.seed('course_schedule', [
      scheduleRow(ceramics.id, []),
      scheduleRow(english.id, [2, 4]),
    ]);
    const first = renderApp(`/lessons/${ceramics.id}`);
    expect(await screen.findByText('Без расписания')).toBeInTheDocument();
    first.unmount();

    renderApp(`/lessons/${english.id}`);
    expect(await screen.findByText('Вт, чт')).toBeInTheDocument();
  });

  it('that is unknown says so, but not before the first pull', async () => {
    const release = syncServer.holdPulls();
    renderApp('/lessons/0c3e4a52-0000-4000-8000-00000000dead');
    await loadingUnder('Занятие');
    expect(screen.queryByText(NOT_FOUND)).not.toBeInTheDocument();

    release();
    expect(await screen.findByText(NOT_FOUND)).toBeInTheDocument();
  });

  it('deleted by the other Member while it is open says so', async () => {
    const swimming = courseRow('Плавание');
    syncServer.seed('course', [swimming]);
    renderApp(`/lessons/${swimming.id}`);
    await screen.findByRole('heading', { level: 1, name: 'Плавание' });

    syncServer.change('course', swimming.id, 'deleted');
    await announceChanges();

    expect(await screen.findByText(NOT_FOUND)).toBeInTheDocument();
  });

  it('goes at once with its Child, deleted here offline', async () => {
    const user = userEvent.setup();
    const swimming = courseRow('Плавание');
    const chess = courseRow('Шахматы', { childId: petya.id });
    syncServer.seed('course', [swimming, chess]);
    const first = renderApp('/lessons');
    await expectCourses(['Маша', 'Плавание | без расписания', 'Петя', 'Шахматы | без расписания']);
    first.unmount();

    const settings = renderApp(`/settings/children/${masha.id}`);
    await user.click(await screen.findByRole('button', { name: /^Удалить/ }));
    const question = await screen.findByRole('dialog');
    expect(question).toHaveTextContent(
      'Списки, профиль, медкарта и занятия ребёнка тоже будут удалены.',
    );
    syncServer.goOffline();
    await user.click(within(question).getByRole('button', { name: 'Удалить' }));
    await waitFor(() => {
      expect(screen.queryByRole('dialog')).not.toBeInTheDocument();
    });
    settings.unmount();

    const list = renderApp('/lessons', { offline: true });
    await expectCourses(['Петя', 'Шахматы | без расписания']);
    list.unmount();
    renderApp(`/lessons/${swimming.id}`, { offline: true });
    expect(await screen.findByText(NOT_FOUND)).toBeInTheDocument();
  });
});
