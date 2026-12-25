import type { TFunction } from 'i18next';
import { memberByline, throughAssistant, type FamilyMember } from '@/features/members';
import { dayParts, localDay, longDay, weekdayOf } from '@/shared/dates';
import { formatMoney } from '@/shared/numbers';
import { capitalized } from '@/shared/text';
import { weekdaysText, type Weekday } from '@/shared/ui';
import { DUE_AT_LEFT, isInBreak, usesUpOne, type Ended, type Lesson } from './courseLessons';
import { scheduleText, type BreakDetails, type Course, type CoursePayment } from './courseRows';

/** The value of a `ListRow` that says how many paid Lessons are left. */
interface CountValue {
  value: string;
  valueTone?: 'attention' | 'danger';
}

/**
 * «6 уроков»; orange when as few are left as make the Course due a Payment (`DUE_AT_LEFT`), unless
 * it is finished; red «долг 1» below zero.
 */
export function countValue(
  t: TFunction,
  course: Pick<Course, 'dueAt' | 'finishedDay'> & { standing: { left: number } },
): CountValue {
  const { dueAt, finishedDay, standing } = course;
  const { left } = standing;
  const isPaymentNear = finishedDay === null && left <= DUE_AT_LEFT[dueAt];
  return leftOrDebt(t, left, t('lessons.left', { count: left }), isPaymentNear);
}

/** The same beside «Осталось уроков»: the number alone, «6»; «долг 1» below zero. */
export function countNumber(t: TFunction, left: number): CountValue {
  return leftOrDebt(t, left, String(left));
}

/**
 * The one place that says a debt and colours a count: red «долг 1» below zero, `text` otherwise,
 * orange when a Payment is near.
 */
function leftOrDebt(t: TFunction, left: number, text: string, isPaymentNear = false): CountValue {
  if (left < 0) return { value: t('lessons.debt', { number: -left }), valueTone: 'danger' };
  return { value: text, ...(isPaymentNear && { valueTone: 'attention' }) };
}

/**
 * The second line of a Course to pay for in «Сегодня»: «Маша · осталось 0 уроков», «Маша · долг 1»;
 * for the Member's own (no `childName`) «Осталось 0 уроков».
 */
export function dueLine(t: TFunction, left: number, childName: string | undefined): string {
  const { value } = leftOrDebt(t, left, t('lessons.remaining', { count: left }));
  return childName === undefined ? capitalized(value) : `${childName} · ${value}`;
}

/** A Lesson's day still to come, at most a year away: «Пн, 28 декабря», never with its year. */
export function nextLessonDay(t: TFunction, day: string): string {
  return withWeekday(t, day, localDay(day));
}

/** A day of a Course's history: «Ср, 23 декабря», with the year when it isn't `now`'s. */
export function pastDay(t: TFunction, day: string, now: Date): string {
  return withWeekday(t, day, now);
}

/**
 * The second line of a moved Lesson: «Перенесён со ср, 30 декабря», with the year when it isn't the
 * one of the day the Lesson is on; `undefined` for any other.
 */
export function movedLine(t: TFunction, { day, movedFrom }: Lesson): string | undefined {
  if (movedFrom === undefined) return undefined;
  const from = `${weekdaysText(t, [weekdayOf(movedFrom)])}, ${longDay(localDay(movedFrom), localDay(day))}`;
  // «со вторника», «со среды»; «с» before the others.
  return [2, 3].includes(weekdayOf(movedFrom))
    ? t('lessons.movedFromSo', { day: from })
    : t('lessons.movedFrom', { day: from });
}

/** What a past Lesson says at the right: «−1», «отменён» or «отменён, −1». */
export function pastValue(t: TFunction, lesson: Lesson): string {
  return [
    ...(lesson.cancelled === true ? [t('lessons.cancelled')] : []),
    ...(usesUpOne(lesson) ? [t('lessons.used')] : []),
  ].join(', ');
}

/**
 * The second line of a Payment in the history: «Отметил Саша · 120 €», «Отметила Даша через Claude»;
 * only the sum while the Member isn't on this device yet; `undefined` with neither.
 */
export function paymentLine(
  t: TFunction,
  payment: CoursePayment,
  members: ReadonlyMap<string, FamilyMember> | undefined,
): string | undefined {
  const byline = memberByline(members, payment.recordedById, payment.paidDay);
  const parts = [
    ...(byline === undefined
      ? []
      : [
          t('lessons.recordedBy', {
            ...byline,
            name: throughAssistant(t, byline.name, payment.via),
          }),
        ]),
    ...(payment.sum === null ? [] : [formatMoney(payment.sum, payment.currency)]),
  ];
  return parts.length === 0 ? undefined : parts.join(' · ');
}

/** «Осталось 1, станет 9», «Долг 3, станет долг 1»: the paid Lessons left now and then. */
export function balanceLine(t: TFunction, now: number, then: number): string {
  return t('lessons.balance', {
    now: capitalized(leftOrDebt(t, now, t('lessons.leftNow', { number: now })).value),
    then: countNumber(t, then).value,
  });
}

/**
 * A Break's days in the row «Перерыв»: «2–10 января», «28 декабря – 10 января», «2 января» for one
 * day, «с 2 января» without a known end. Never with the year: it is one now or within a year.
 */
export function breakText(t: TFunction, { firstDay, lastDay }: BreakDetails): string {
  return lastDay === null
    ? t('lessons.breakSince', { day: dayAndMonth(firstDay) })
    : daysText(firstDay, lastDay, dayAndMonth);
}

/**
 * An ended Break in a Course's history: «Перерыв, 2–10 января», with the year when it isn't
 * `now`'s, once if both days are of it: «Перерыв, 28 декабря 2025 – 10 января», «Перерыв,
 * 28 ноября – 2 декабря 2025».
 */
export function endedBreakText(
  t: TFunction,
  { firstDay, lastDay }: Ended<BreakDetails>,
  now: Date,
): string {
  return t('lessons.endedBreak', {
    days: daysText(firstDay, lastDay, (day) => longDay(localDay(day), now)),
  });
}

/** From the first day to the last, `write` giving a day; what both share is said once, at the end. */
function daysText(firstDay: string, lastDay: string, write: (day: string) => string): string {
  if (firstDay === lastDay) return write(lastDay);
  const [from, to] = [dayParts(firstDay), dayParts(lastDay)];
  if (from.year !== to.year) return `${write(firstDay)} – ${write(lastDay)}`;
  return from.month === to.month
    ? `${String(from.day)}–${write(lastDay)}`
    : `${dayAndMonth(firstDay)} – ${write(lastDay)}`;
}

/**
 * What a Course's row says under its name: its weekdays («пн, ср, пт», «без расписания») or, on a
 * day of its Break, «перерыв до 10 января», «перерыв с 2 января» without a known end.
 */
export function courseLine(
  t: TFunction,
  course: { weekdays: readonly Weekday[]; currentBreak: BreakDetails | undefined },
  today: string,
): string {
  const { weekdays, currentBreak } = course;
  if (currentBreak === undefined || !isInBreak(currentBreak, today)) {
    return scheduleText(t, weekdays);
  }
  const { firstDay, lastDay } = currentBreak;
  return lastDay === null
    ? t('lessons.onBreakSince', { day: dayAndMonth(firstDay) })
    : t('lessons.onBreakUntil', { day: dayAndMonth(lastDay) });
}

/** «10 января», whatever the year. */
function dayAndMonth(day: string): string {
  return longDay(localDay(day), localDay(day));
}

function withWeekday(t: TFunction, day: string, sameYearAs: Date): string {
  const weekday = capitalized(weekdaysText(t, [weekdayOf(day)]));
  return `${weekday}, ${longDay(localDay(day), sameYearAs)}`;
}
