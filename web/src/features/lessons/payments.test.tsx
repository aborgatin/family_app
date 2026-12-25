import { screen, waitFor, within } from '@testing-library/react';
import userEvent, { type UserEvent } from '@testing-library/user-event';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { anna, boris, masha, membersHandler, sessionHandler, UUID_V4 } from '@/test/fixtures';
import { courseRow, paymentRow, scheduleRow } from '@/test/lessons';
import { renderApp } from '@/test/renderApp';
import { server } from '@/test/server';
import { announceChanges, reconnect, syncServer } from '@/test/syncServer';
import { localStore } from '@/shared/sync/localStore';

// Payments of a Course on its screen (spec #330, ticket #334): «Отметить оплату», the sheet
// «Оплата», and their rows in the history.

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

/** Seeds Маша's Course «Плавание» with these weekdays from its first day. */
function seedCourse({
  weekdays = [],
  ...fields
}: { weekdays?: number[] } & Record<string, unknown>) {
  const course = courseRow('Плавание', fields);
  syncServer.seed('course', [course]);
  syncServer.seed('course_schedule', [scheduleRow(course.id, weekdays, course.firstDay)]);
  return course;
}

const RECORD = 'Отметить оплату';

async function openSheet(user: UserEvent, button: string | RegExp = RECORD) {
  await user.click(await screen.findByRole('button', { name: button }));
  return within(await screen.findByRole('dialog', { name: 'Оплата' }));
}
type PaymentSheet = Awaited<ReturnType<typeof openSheet>>;

const lessons = (sheet: PaymentSheet) =>
  within(sheet.getByRole('group', { name: 'Уроков' })).getByRole('status');
const sum = (sheet: PaymentSheet) => sheet.getByRole('textbox', { name: 'Сумма' });
const day = (sheet: PaymentSheet) => sheet.getByLabelText('Дата');
const press = (user: UserEvent, sheet: PaymentSheet, name: string) =>
  user.click(sheet.getByRole('button', { name }));

/** «Осталось уроков» on the screen reads `count`. */
async function expectLeft(count: string) {
  const label = await screen.findByText('Осталось уроков');
  await waitFor(() => {
    expect(label.parentElement?.parentElement).toHaveTextContent(`Осталось уроков${count}`);
  });
}

/** The rows of «История», top to bottom: the day, its second line if any, the value. */
async function expectHistory(rows: string[]) {
  await waitFor(() => {
    const [, cell] = screen.queryByRole('region', { name: 'История' })?.children ?? [];
    expect(
      Array.from(cell?.children ?? [], (row) =>
        Array.from(row.querySelectorAll(':scope > span > span, :scope > span:not(:has(span))'))
          .map((part) => part.textContent.replaceAll('\u00a0', ' '))
          .join(' | '),
      ),
    ).toEqual(rows);
  });
}

async function closed() {
  await waitFor(() => {
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument();
  });
}

describe('«Отметить оплату»', () => {
  it('records the usual Payment in two taps: the Package’s Lessons and sum, today', async () => {
    const user = userEvent.setup();
    const course = seedCourse({ alreadyPaid: 1, packageSum: 12500, packageCurrency: 'RUB' });
    renderApp(`/lessons/${course.id}`);

    const sheet = await openSheet(user);
    expect(lessons(sheet)).toHaveTextContent('8');
    expect(sum(sheet)).toHaveValue('12\u00a0500');
    expect(sheet.getByRole('combobox', { name: 'Валюта' })).toHaveValue('RUB');
    expect(day(sheet)).toHaveValue('2026-12-25');
    expect(sheet.getByText('Осталось 1, станет 9')).toBeInTheDocument();
    expect(sheet.queryByRole('button', { name: 'Удалить оплату' })).not.toBeInTheDocument();
    await press(user, sheet, 'Готово');

    await closed();
    await expectLeft('9');
    await expectHistory(['Пт, 25 декабря | Отметила Анна · 12 500 ₽ | +8']);
    await waitFor(() => {
      expect(syncServer.operations('course_payment')).toEqual([
        {
          table: 'course_payment',
          id: expect.stringMatching(UUID_V4) as string,
          op: 'upsert',
          fields: {
            courseId: course.id,
            lessons: 8,
            sum: 12500,
            currency: 'RUB',
            paidDay: '2026-12-25',
          },
        },
      ]);
    });
  });

  it('has no «Сумма» for a Course without a usual one, nor does the row', async () => {
    const user = userEvent.setup();
    const course = seedCourse({ alreadyPaid: -1, packageLessons: 1 });
    renderApp(`/lessons/${course.id}`);

    const sheet = await openSheet(user);
    expect(sheet.queryByRole('textbox', { name: 'Сумма' })).not.toBeInTheDocument();
    expect(sheet.getByText('Долг 1, станет 0')).toBeInTheDocument();
    await press(user, sheet, 'Готово');

    await expectLeft('0');
    await expectHistory(['Пт, 25 декабря | Отметила Анна | +1']);
  });

  it('says what the count becomes as the number changes, a debt left too', async () => {
    const user = userEvent.setup();
    const course = seedCourse({ alreadyPaid: -3, packageLessons: 2 });
    renderApp(`/lessons/${course.id}`);

    const sheet = await openSheet(user);
    expect(sheet.getByText('Долг 3, станет долг 1')).toBeInTheDocument();
    await press(user, sheet, 'Больше уроков');
    expect(sheet.getByText('Долг 3, станет 0')).toBeInTheDocument();
    await press(user, sheet, 'Больше уроков');
    expect(sheet.getByText('Долг 3, станет 1')).toBeInTheDocument();
    await press(user, sheet, 'Меньше уроков');
    await press(user, sheet, 'Меньше уроков');
    await press(user, sheet, 'Меньше уроков');
    expect(sheet.getByText('Долг 3, станет долг 2')).toBeInTheDocument();
    expect(sheet.getByRole('button', { name: 'Меньше уроков' })).toBeDisabled();
  });

  it('takes at most 100 Lessons', async () => {
    const user = userEvent.setup();
    const course = seedCourse({ packageLessons: 99 });
    renderApp(`/lessons/${course.id}`);

    const sheet = await openSheet(user);
    await press(user, sheet, 'Больше уроков');
    expect(lessons(sheet)).toHaveTextContent('100');
    expect(sheet.getByRole('button', { name: 'Больше уроков' })).toBeDisabled();
  });

  it('takes another number, sum, currency and day than the usual ones', async () => {
    const user = userEvent.setup();
    const course = seedCourse({ packageLessons: 2, packageSum: 120 });
    renderApp(`/lessons/${course.id}`);

    const sheet = await openSheet(user);
    await press(user, sheet, 'Больше уроков');
    await user.clear(sum(sheet));
    await user.type(sum(sheet), '5000,50');
    await user.selectOptions(sheet.getByRole('combobox', { name: 'Валюта' }), 'RUB');
    await user.clear(day(sheet));
    await user.type(day(sheet), '2025-12-25');
    await press(user, sheet, 'Готово');

    await expectHistory(['Чт, 25 декабря 2025 | Отметила Анна · 5 000,50 ₽ | +3']);
    await expectLeft('3');
  });

  it('may leave the sum out this once', async () => {
    const user = userEvent.setup();
    const course = seedCourse({ packageSum: 120 });
    renderApp(`/lessons/${course.id}`);

    const sheet = await openSheet(user);
    await user.clear(sum(sheet));
    await press(user, sheet, 'Готово');

    await expectHistory(['Пт, 25 декабря | Отметила Анна | +8']);
  });

  it.each(['0', '1000000,01', '10,005', 'сто'])('refuses the sum «%s»', async (typed) => {
    const user = userEvent.setup();
    const course = seedCourse({ packageSum: 120 });
    renderApp(`/lessons/${course.id}`);

    const sheet = await openSheet(user);
    await user.clear(sum(sheet));
    await user.type(sum(sheet), typed);
    await press(user, sheet, 'Готово');

    expect(sum(sheet)).toBeInvalid();
    expect(sum(sheet)).toHaveAccessibleDescription(
      'Сумма — от 0,01 до 1 000 000, не больше двух знаков после запятой',
    );
    expect(syncServer.operations('course_payment')).toEqual([]);
  });

  it.each([
    ['', 'Заполните это поле'],
    ['2026-12-26', 'Дата — не позже сегодняшней и не раньше чем год назад'],
    ['2025-12-24', 'Дата — не позже сегодняшней и не раньше чем год назад'],
  ])('refuses the day «%s»', async (typed, message) => {
    const user = userEvent.setup();
    const course = seedCourse({});
    renderApp(`/lessons/${course.id}`);

    const sheet = await openSheet(user);
    await user.clear(day(sheet));
    if (typed !== '') await user.type(day(sheet), typed);
    await press(user, sheet, 'Готово');

    expect(day(sheet)).toBeInvalid();
    expect(day(sheet)).toHaveAccessibleDescription(message);
    expect(syncServer.operations('course_payment')).toEqual([]);
  });

  it('records nothing with «Отмена»', async () => {
    const user = userEvent.setup();
    const course = seedCourse({ alreadyPaid: 1 });
    renderApp(`/lessons/${course.id}`);

    await press(user, await openSheet(user), 'Отмена');

    await closed();
    await expectLeft('1');
    expect(syncServer.operations('course_payment')).toEqual([]);
  });
});

describe('Payments in the history', () => {
  it('stand by day under that day’s Lesson, with who recorded them and the sum, if any', async () => {
    const course = seedCourse({ weekdays: [1, 3], firstDay: '2026-12-16' });
    syncServer.seed('course_payment', [
      paymentRow(course.id, 4, '2026-12-21', { recordedById: boris.id, sum: 120 }),
      paymentRow(course.id, 8, '2026-12-20', { via: 'Claude', sum: 99.5 }),
      paymentRow(course.id, 1, '2026-12-23'),
      paymentRow(course.id, 2, '2026-12-01', { recordedById: 'unknown', sum: 10 }),
      paymentRow(course.id, 3, '2026-11-30', { recordedById: 'unknown' }),
    ]);
    renderApp(`/lessons/${course.id}`);

    await expectHistory([
      'Ср, 23 декабря | −1',
      'Ср, 23 декабря | Отметила Анна | +1',
      'Пн, 21 декабря | −1',
      'Пн, 21 декабря | Отметил Борис · 120 € | +4',
      'Вс, 20 декабря | Отметила Анна через Claude · 99,50 € | +8',
      'Ср, 16 декабря | −1',
      'Вт, 1 декабря | 10 € | +2',
      'Пн, 30 ноября | +3',
    ]);
    await expectLeft('15');
  });

  it('are named neutrally for a Member without a Grammatical gender', async () => {
    syncServer.change('member', boris.id, { grammaticalGender: null });
    const course = seedCourse({});
    syncServer.seed('course_payment', [
      paymentRow(course.id, 4, '2026-12-21', { recordedById: boris.id }),
    ]);
    renderApp(`/lessons/${course.id}`);

    await expectHistory(['Пн, 21 декабря | Отмечено: Борис | +4']);
  });

  it('count towards the last 10, the rest open with «Показать все»', async () => {
    const user = userEvent.setup();
    const course = seedCourse({ weekdays: [1, 2, 3, 4, 5, 6, 7], firstDay: '2026-12-15' });
    syncServer.seed('course_payment', [
      paymentRow(course.id, 8, '2026-12-24'),
      paymentRow(course.id, 8, '2026-12-10'),
    ]);
    renderApp(`/lessons/${course.id}`);

    const showAll = await screen.findByRole('button', { name: 'Показать все' });
    expect(screen.getAllByText('−1')).toHaveLength(9);
    expect(screen.getAllByText('+8')).toHaveLength(1);
    await user.click(showAll);

    expect(await screen.findAllByText('−1')).toHaveLength(10);
    expect(screen.getAllByText('+8')).toHaveLength(2);
  });

  it('keep their sum and currency when the Package changes', async () => {
    const course = seedCourse({ packageSum: 120 });
    syncServer.seed('course_payment', [paymentRow(course.id, 8, '2026-12-21', { sum: 120 })]);
    renderApp(`/lessons/${course.id}`);
    await expectHistory(['Пн, 21 декабря | Отметила Анна · 120 € | +8']);

    syncServer.change('course', course.id, {
      name: 'Бассейн',
      packageSum: 15000,
      packageCurrency: 'RUB',
    });
    await announceChanges();

    await screen.findByRole('heading', { level: 1, name: 'Бассейн' });
    await expectHistory(['Пн, 21 декабря | Отметила Анна · 120 € | +8']);
  });
});

describe('A Payment opened from the history', () => {
  it('is corrected in the same sheet: only what changed is sent, whoever recorded it stays', async () => {
    const user = userEvent.setup();
    const course = seedCourse({ alreadyPaid: 1, packageSum: 500, packageCurrency: 'RUB' });
    const payment = paymentRow(course.id, 8, '2026-12-21', { sum: 120, recordedById: boris.id });
    syncServer.seed('course_payment', [payment]);
    renderApp(`/lessons/${course.id}`);

    const sheet = await openSheet(user, /^Пн, 21 декабря/);
    expect(lessons(sheet)).toHaveTextContent('8');
    expect(sum(sheet)).toHaveValue('120');
    expect(sheet.getByRole('combobox', { name: 'Валюта' })).toHaveValue('EUR');
    expect(day(sheet)).toHaveValue('2026-12-21');
    await press(user, sheet, 'Меньше уроков');
    expect(sheet.getByText('Осталось 9, станет 8')).toBeInTheDocument();
    await press(user, sheet, 'Готово');

    await closed();
    await expectLeft('8');
    await expectHistory(['Пн, 21 декабря | Отметил Борис · 120 € | +7']);
    await waitFor(() => {
      expect(syncServer.operations('course_payment')).toEqual([
        { table: 'course_payment', id: payment.id, op: 'upsert', fields: { lessons: 7 } },
      ]);
    });
  });

  it('has «Сумма» when it was paid with one, or the Course has a usual one by now', async () => {
    const user = userEvent.setup();
    const withoutUsual = seedCourse({});
    syncServer.seed('course_payment', [paymentRow(withoutUsual.id, 8, '2026-12-21', { sum: 120 })]);
    const first = renderApp(`/lessons/${withoutUsual.id}`);
    expect(sum(await openSheet(user, /^Пн, 21 декабря/))).toHaveValue('120');
    first.unmount();

    const withUsual = seedCourse({ packageSum: 500 });
    syncServer.seed('course_payment', [paymentRow(withUsual.id, 8, '2026-12-22')]);
    renderApp(`/lessons/${withUsual.id}`);
    expect(sum(await openSheet(user, /^Вт, 22 декабря/))).toHaveValue('');
  });

  it('keeps a day older than a year', async () => {
    const user = userEvent.setup();
    const course = seedCourse({});
    syncServer.seed('course_payment', [paymentRow(course.id, 8, '2025-06-02')]);
    renderApp(`/lessons/${course.id}`);

    const sheet = await openSheet(user, /^Пн, 2 июня 2025/);
    await press(user, sheet, 'Больше уроков');
    await press(user, sheet, 'Готово');

    await expectHistory(['Пн, 2 июня 2025 | Отметила Анна | +9']);
  });

  it('is deleted after asking, and the count follows at once', async () => {
    const user = userEvent.setup();
    const course = seedCourse({ alreadyPaid: 1 });
    const payment = paymentRow(course.id, 8, '2026-12-21');
    syncServer.seed('course_payment', [payment]);
    renderApp(`/lessons/${course.id}`);
    await expectLeft('9');

    await press(user, await openSheet(user, /^Пн, 21 декабря/), 'Удалить оплату');
    const question = within(await screen.findByRole('dialog', { name: 'Удалить оплату?' }));
    expect(syncServer.operations('course_payment')).toEqual([]);
    await user.click(question.getByRole('button', { name: 'Удалить' }));

    await closed();
    await expectLeft('1');
    expect(screen.queryByRole('region', { name: 'История' })).not.toBeInTheDocument();
    await waitFor(() => {
      expect(syncServer.row('course_payment', payment.id)).toBeUndefined();
    });
  });
});

describe('Offline', () => {
  it('records, corrects and deletes, kept across a restart and sent on reconnecting', async () => {
    const user = userEvent.setup();
    const course = seedCourse({});
    const wrong = paymentRow(course.id, 5, '2026-12-22');
    const extra = paymentRow(course.id, 3, '2026-12-21');
    syncServer.seed('course_payment', [wrong, extra]);
    const first = renderApp(`/lessons/${course.id}`);
    await expectLeft('8');
    syncServer.goOffline();

    await press(user, await openSheet(user), 'Готово');
    await closed();
    const correction = await openSheet(user, /^Вт, 22 декабря/);
    await press(user, correction, 'Меньше уроков');
    await press(user, correction, 'Готово');
    await closed();
    await press(user, await openSheet(user, /^Пн, 21 декабря/), 'Удалить оплату');
    await user.click(await screen.findByRole('button', { name: 'Удалить' }));
    await closed();
    const history = ['Пт, 25 декабря | Отметила Анна | +8', 'Вт, 22 декабря | Отметила Анна | +4'];
    await expectHistory(history);
    first.unmount();

    renderApp(`/lessons/${course.id}`, { offline: true });
    await expectLeft('12');
    await expectHistory(history);
    expect(syncServer.operations('course_payment')).toEqual([]);

    reconnect();
    await waitFor(() => {
      expect(
        syncServer
          .rows('course_payment')
          .map((row) => row.lessons)
          .sort(),
      ).toEqual([4, 8]);
    });
    await expectHistory(history);
  });

  it('keeps its Payment beside the one the other Member recorded for the same day', async () => {
    const user = userEvent.setup();
    const course = seedCourse({});
    renderApp(`/lessons/${course.id}`);
    await expectLeft('0');
    syncServer.goOffline();
    await press(user, await openSheet(user), 'Готово');
    await expectLeft('8');

    syncServer.seed('course_payment', [
      paymentRow(course.id, 4, '2026-12-25', { recordedById: boris.id }),
    ]);
    reconnect();

    await expectLeft('12');
    expect(screen.getByText('Отметила Анна')).toBeInTheDocument();
    expect(screen.getByText('Отметил Борис')).toBeInTheDocument();
    expect(syncServer.rows('course_payment')).toHaveLength(2);
  });
});

it('leaves this device with its Course, deleted by the other Member', async () => {
  const course = seedCourse({});
  syncServer.seed('course_payment', [paymentRow(course.id, 4, '2026-12-21')]);
  renderApp(`/lessons/${course.id}`);
  await expectLeft('4');
  // The server's word that the Payment went with it comes later than the Course's.
  syncServer.change('course', course.id, 'hidden');
  await announceChanges();

  expect(await screen.findByText('Такого занятия нет: возможно, его удалили.')).toBeInTheDocument();
  // No screen can show a Payment without its Course, so the store itself is asked.
  await waitFor(async () => {
    expect(await localStore.rows('course_payment').count()).toBe(0);
  });
});
