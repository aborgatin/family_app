import { screen, within } from '@testing-library/react';
import userEvent, { type UserEvent } from '@testing-library/user-event';
import { describe, expect, it, vi } from 'vitest';
import { anna, boris, itemRow, listRow, petya, pinRow, sessionHandler } from '@/test/fixtures';
import { bringToForeground } from '@/test/foreground';
import { expectNoToday, expectToday } from '@/test/home';
import {
  addedLessonRow,
  breakRow,
  changeRow,
  courseRow,
  paymentRow,
  scheduleRow,
  seedCourse,
  setUpLessonsTests,
} from '@/test/lessons';
import { listIconOf } from '@/test/listIcon';
import { backLink } from '@/test/navBar';
import { upgradeStoreFrom } from '@/test/olderStore';
import { renderApp } from '@/test/renderApp';
import { server } from '@/test/server';
import { press, sheetClosed } from '@/test/sheet';
import { reconnect, syncServer } from '@/test/syncServer';

// The Courses due a Payment in «Сегодня» on Home (spec #330, ticket #338). It is Friday 25 December
// 2026. The rule itself: lessons/courseLessons.test.ts.

setUpLessonsTests();

const chores = listRow(1, 'Дом', 'TODO');
const DUE = 'Оплатить: Плавание';

/** «Дом» is pinned: once it shows in «Закреплённые», the first pull has come. */
function seedPinnedList() {
  syncServer.seed('list', [chores]);
  syncServer.seed('pin', [pinRow(1, chores.id)]);
}

/** Маша's «Плавание» on Fridays, due today with none left (4, 11 and 18 December paid for). */
const seedSwimming = (fields: Record<string, unknown> = {}) =>
  seedCourse('Плавание', { weekdays: [5], alreadyPaid: 3, firstDay: '2026-12-04', ...fields });

/**
 * Anna's own «Йога», every day from this one of December 2026 and never paid for: its debt says
 * which day the screen shows, so a row that isn't beside it isn't just late.
 */
function seedYoga(fromDay: number) {
  seedCourse('Йога', {
    childId: null,
    memberId: anna.id,
    weekdays: [1, 2, 3, 4, 5, 6, 7],
    firstDay: `2026-12-${String(fromDay).padStart(2, '0')}`,
  });
}
/** Its row this many days after its first one. */
const yoga = (days: number) =>
  `Оплатить: Йога${days === 0 ? 'Осталось 0 уроков' : `Долг ${String(days)}`}`;

/** The app at noon of this December 2026 day (32: 1 January), back in the foreground. */
function comeBackOn(day: number) {
  vi.setSystemTime(new Date(2026, 11, day, 12, 0));
  bringToForeground();
}

/** Opens the Course from its row in «Сегодня». */
async function openFromToday(user: UserEvent, name = DUE) {
  await user.click(await screen.findByRole('link', { name: new RegExp(name) }));
}

describe('A Course due a Payment', () => {
  it.each([
    [{}, 'Маша · осталось 0 уроков'],
    [{ dueAt: 'LAST_PAID', alreadyPaid: 4 }, 'Маша · остался 1 урок'],
    [{ alreadyPaid: 2 }, 'Маша · долг 1'],
    [{ childId: null, memberId: anna.id }, 'Осталось 0 уроков'],
    [{ childId: null, memberId: anna.id, alreadyPaid: 1 }, 'Долг 2'],
  ])('is a row of «Сегодня», there with it alone: %o', async (fields, line) => {
    seedSwimming(fields);
    renderApp('/');

    await expectToday([`${DUE}${line}`]);
  });

  it('is led by the Course’s icon', async () => {
    seedSwimming({ icon: 'sport', iconColor: 'green' });
    renderApp('/');

    const row = await screen.findByRole('link', { name: new RegExp(DUE) });
    expect(listIconOf(row)).toBe('sport/green');
  });

  it('is not there while more are paid for', async () => {
    seedPinnedList();
    seedSwimming({ alreadyPaid: 4 });
    renderApp('/');

    await expectNoToday('Дом');
  });

  it('opens the Course, whose back goes to «Семья»', async () => {
    const user = userEvent.setup();
    const swimming = seedSwimming();
    const app = renderApp('/');

    await openFromToday(user);
    expect(await screen.findByRole('heading', { level: 1, name: 'Плавание' })).toBeInTheDocument();
    expect(app.location()).toBe(`/lessons/${swimming.id}`);

    await user.click(backLink());
    await expectToday([`${DUE}Маша · осталось 0 уроков`]);
    expect(app.location()).toBe('/');
  });

  it('stands above the todo items, in the list’s order, and doesn’t count towards «Ещё N»', async () => {
    seedCourse('Керамика', {
      childId: null,
      memberId: anna.id,
      weekdays: [5],
      firstDay: '2026-12-25',
    });
    seedCourse('Шахматы', { childId: petya.id, weekdays: [5], firstDay: '2026-12-25' });
    seedSwimming();
    seedCourse('Английский', { weekdays: [5], firstDay: '2026-12-25' });
    syncServer.seed('list', [chores]);
    syncServer.seed(
      'item',
      [1, 2, 3, 4, 5, 6].map((n) =>
        itemRow(n, chores.id, `Дело ${String(n)}`, { dueDate: '2026-12-25' }),
      ),
    );
    renderApp('/');

    await expectToday([
      'Оплатить: АнглийскийМаша · осталось 0 уроков',
      'Оплатить: ПлаваниеМаша · осталось 0 уроков',
      'Оплатить: ШахматыПетя · осталось 0 уроков',
      'Оплатить: КерамикаОсталось 0 уроков',
      ...[1, 2, 3, 4, 5].map((n) => `○ Дело ${String(n)}Сегодня · Дом`),
      'Ещё 1',
    ]);
  });
});

describe('Each Member', () => {
  // What the pull brings to each: a Child's Course, and only their own one.
  it.each([
    [anna, 'Керамика'],
    [boris, 'Гитара'],
  ])('sees a Child’s Course and their own: %o', async (member, own) => {
    server.use(sessionHandler({ bootstrapRequired: false, member }).handler);
    seedSwimming();
    seedCourse(own, { childId: null, memberId: member.id, weekdays: [5], firstDay: '2026-12-25' });
    renderApp('/');

    await expectToday([`${DUE}Маша · осталось 0 уроков`, `Оплатить: ${own}Осталось 0 уроков`]);
  });
});

describe('A Payment', () => {
  it('takes the row away offline, even one smaller than the debt, until the next Lesson’s day; deleted, brings it back', async () => {
    const user = userEvent.setup();
    seedYoga(25);
    seedSwimming({ alreadyPaid: 0, packageLessons: 1 });
    renderApp('/');
    await expectToday([`${DUE}Маша · долг 3`, yoga(0)]);
    syncServer.goOffline();

    await openFromToday(user);
    await user.click(await screen.findByRole('button', { name: 'Добавить оплату' }));
    const sheet = within(await screen.findByRole('dialog', { name: 'Оплата' }));
    expect(sheet.getByText('Долг 3, станет долг 2')).toBeInTheDocument();
    await press(user, sheet, 'Готово');
    await sheetClosed();
    await user.click(backLink());
    await expectToday([yoga(0)]);

    comeBackOn(31);
    await expectToday([yoga(6)]);
    comeBackOn(32);
    await expectToday([`${DUE}Маша · долг 3`, yoga(7)]);

    // Back on 25 December, the Payment is deleted.
    comeBackOn(25);
    await expectToday([yoga(0)]);
    await user.click(await screen.findByRole('link', { name: 'Занятия' }));
    await user.click(await screen.findByRole('link', { name: /^Плавание/ }));
    await user.click(await screen.findByRole('button', { name: /^Пт, 25 декабря.*\+1/ }));
    await user.click(await screen.findByRole('button', { name: 'Удалить оплату' }));
    await user.click(await screen.findByRole('button', { name: 'Удалить' }));
    await sheetClosed();
    await user.click(backLink());
    await user.click(await screen.findByRole('link', { name: 'Семья' }));
    await expectToday([`${DUE}Маша · долг 3`, yoga(0)]);
  });

  it('of the other Member takes the row away once pulled', async () => {
    seedYoga(25);
    const swimming = seedSwimming();
    renderApp('/');
    await expectToday([`${DUE}Маша · осталось 0 уроков`, yoga(0)]);

    syncServer.seed('course_payment', [
      paymentRow(swimming.id, 8, '2026-12-25', { recordedById: boris.id }),
    ]);
    reconnect();

    await expectToday([yoga(0)]);
  });

  it('dated before the Lesson’s day that leaves a debt keeps the row', async () => {
    const swimming = seedSwimming({ alreadyPaid: 0 });
    syncServer.seed('course_payment', [paymentRow(swimming.id, 1, '2026-12-24')]);
    renderApp('/');

    await expectToday([`${DUE}Маша · долг 2`]);
  });
});

it('comes once per Payment with a Package of 2, not after every Lesson', async () => {
  seedYoga(4);
  const swimming = seedCourse('Плавание', {
    weekdays: [5],
    packageLessons: 2,
    firstDay: '2026-12-04',
  });
  syncServer.seed('course_payment', [paymentRow(swimming.id, 2, '2026-12-04')]);
  vi.setSystemTime(new Date(2026, 11, 4, 12, 0));
  renderApp('/');

  await expectToday([yoga(0)]);
  comeBackOn(11);
  await expectToday([yoga(7)]);
  comeBackOn(17);
  await expectToday([yoga(13)]);
  comeBackOn(18);
  await expectToday([`${DUE}Маша · осталось 0 уроков`, yoga(14)]);
});

it('comes at the device’s midnight on the open Home', async () => {
  vi.setSystemTime(new Date(2026, 11, 24, 23, 59, 59, 0));
  seedYoga(24);
  seedSwimming();
  renderApp('/');
  await expectToday([yoga(0)]);

  // Only `Date` is faked: the real timer set for a second later fires with the clock moved on.
  vi.setSystemTime(new Date(2026, 11, 25, 0, 0, 0, 0));
  await screen.findByRole('link', { name: new RegExp(DUE) }, { timeout: 3000 });
  await expectToday([`${DUE}Маша · осталось 0 уроков`, yoga(1)]);
});

describe('No row', () => {
  it.each([false, true])(
    'on a day whose Lesson is cancelled, «Списать урок» %s',
    async (stillCounts) => {
      seedYoga(25);
      const swimming = seedSwimming();
      syncServer.seed('lesson_change', [
        changeRow(swimming.id, '2026-12-25', { cancelled: true, stillCounts }),
      ]);
      renderApp('/');

      await expectToday([yoga(0)]);
    },
  );

  it('during a Break, nor after it until the next Lesson’s day', async () => {
    seedYoga(25);
    const swimming = seedSwimming({ alreadyPaid: 0 });
    syncServer.seed('course_break', [breakRow(swimming.id, '2026-12-21', '2026-12-26')]);
    renderApp('/');

    await expectToday([yoga(0)]);
    comeBackOn(27);
    await expectToday([yoga(2)]);
    comeBackOn(32);
    await expectToday([`${DUE}Маша · долг 3`, yoga(7)]);
  });

  it('for a finished Course', async () => {
    seedYoga(25);
    seedSwimming({ finishedDay: '2026-12-25' });
    renderApp('/');

    await expectToday([yoga(0)]);
  });

  it('after a resumption until the next Lesson’s day', async () => {
    seedYoga(25);
    const swimming = courseRow('Плавание', { firstDay: '2026-12-04', resumedDay: '2026-12-25' });
    syncServer.seed('course', [swimming]);
    syncServer.seed('course_schedule', [
      scheduleRow(swimming.id, [5], '2026-12-04'),
      scheduleRow(swimming.id, [], '2026-12-12'),
      scheduleRow(swimming.id, [6], '2026-12-25'),
    ]);
    renderApp('/');

    await expectToday([yoga(0)]);
    comeBackOn(26);
    await expectToday([`${DUE}Маша · долг 2`, yoga(1)]);
  });
});

it('comes for an added Lesson of a Course without a schedule', async () => {
  const swimming = seedCourse('Плавание');
  syncServer.seed('lesson_change', [addedLessonRow(swimming.id, '2026-12-25')]);
  renderApp('/');

  await expectToday([`${DUE}Маша · осталось 0 уроков`]);
});

it('leaves the other rows there just after an update, before the Courses were ever pulled', async () => {
  const release = syncServer.holdPulls();
  await upgradeStoreFrom(25, async (older) => {
    await older.table('list').put(chores);
    await older.table('item').put(itemRow(1, chores.id, 'Полить цветы', { dueDate: '2026-12-25' }));
    await older.table('meta').put({ key: 'version', value: 100 });
  });
  renderApp('/');

  await expectToday(['○ Полить цветыСегодня · Дом']);
  release();
});
