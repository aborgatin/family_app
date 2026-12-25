import type { TFunction } from 'i18next';
import { memberByline, throughAssistant, type FamilyMember } from '@/features/members';
import { localDay, longDay, weekdayOf } from '@/shared/dates';
import { formatMoney } from '@/shared/numbers';
import { capitalized } from '@/shared/text';
import { weekdaysText } from '@/shared/ui';
import { usesUpOne, type Lesson } from './courseLessons';
import type { CoursePayment } from './courseRows';

/** The value of a `ListRow` that says how many paid Lessons are left, red in debt. */
interface CountValue {
  value: string;
  valueTone?: 'danger';
}

/** «6 уроков»; «долг 1» below zero. */
export function countValue(t: TFunction, left: number): CountValue {
  return left < 0 ? debtValue(t, left) : { value: t('lessons.left', { count: left }) };
}

/** The same beside «Осталось уроков»: the number alone, «6»; «долг 1» below zero. */
export function countNumber(t: TFunction, left: number): CountValue {
  return left < 0 ? debtValue(t, left) : { value: String(left) };
}

function debtValue(t: TFunction, left: number): CountValue {
  return { value: t('lessons.debt', { number: -left }), valueTone: 'danger' };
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
    now:
      now < 0
        ? capitalized(t('lessons.debt', { number: -now }))
        : t('lessons.leftNow', { number: now }),
    then: then < 0 ? t('lessons.debt', { number: -then }) : String(then),
  });
}

function withWeekday(t: TFunction, day: string, sameYearAs: Date): string {
  const weekday = capitalized(weekdaysText(t, [weekdayOf(day)]));
  return `${weekday}, ${longDay(localDay(day), sameYearAs)}`;
}
