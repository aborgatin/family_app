import type { TFunction } from 'i18next';
import { localDay, longDay, weekdayOf } from '@/shared/dates';
import { capitalized } from '@/shared/text';
import { weekdaysText } from '@/shared/ui';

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
export function pastLessonDay(t: TFunction, day: string, now: Date): string {
  return withWeekday(t, day, now);
}

function withWeekday(t: TFunction, day: string, sameYearAs: Date): string {
  const weekday = capitalized(weekdaysText(t, [weekdayOf(day)]));
  return `${weekday}, ${longDay(localDay(day), sameYearAs)}`;
}
