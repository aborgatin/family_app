import type { TFunction } from 'i18next';

// Days written `YYYY-MM-DD` (a birthday, a Due date): wall-calendar days, the same on every device.

/** The day's numbers: the year, the month (1–12) and the day of the month. */
export function dayParts(day: string): { year: number; month: number; day: number } {
  // Slices, not `split`: the Lessons rule walks a Course day by day, and this is most of its time.
  return {
    year: Number(day.slice(0, 4)),
    month: Number(day.slice(5, 7)),
    day: Number(day.slice(8, 10)),
  };
}

/** The day at its local midnight: the day as written, whatever the device's time zone. */
export function localDay(day: string): Date {
  const { year, month, day: date } = dayParts(day);
  return new Date(year, month - 1, date);
}

/**
 * The moment at `time` (`HH:MM`, wall-clock) on `day` (`YYYY-MM-DD`), in the device's time zone;
 * `24:00` is the next day's midnight.
 */
export function localMoment(day: string, time: string): Date {
  const { year, month, day: date } = dayParts(day);
  const [hours = 0, minutes = 0] = time.split(':').map(Number);
  return new Date(year, month - 1, date, hours, minutes);
}

/**
 * Whole calendar days from `now`'s day to `day` (`YYYY-MM-DD`): 0 today, 1 tomorrow, -1 yesterday,
 * whatever the clock changes in between.
 */
export function daysFromToday(day: string, now: Date): number {
  const { year, month, day: date } = dayParts(day);
  const today = Date.UTC(now.getFullYear(), now.getMonth(), now.getDate());
  return Math.round((Date.UTC(year, month - 1, date) - today) / 86_400_000);
}

/** «12 нояб.», with the year when it isn't `now`'s («5 мар. 2025 г.»). */
export function shortDay(day: Date, now: Date): string {
  return new Intl.DateTimeFormat('ru', {
    day: 'numeric',
    month: 'short',
    ...(day.getFullYear() !== now.getFullYear() && { year: 'numeric' }),
  }).format(day);
}

/**
 * A day (`YYYY-MM-DD`) as the app writes it next to `now`: «Сегодня», «Завтра» or «Вчера» for those
 * days of the device's calendar, else `shortDay` («15 нояб.», with the year when it isn't this one).
 */
export function dayText(t: TFunction, day: string, now: Date): string {
  const days = daysFromToday(day, now);
  if (days === 0) return t('dates.today');
  if (days === 1) return t('dates.tomorrow');
  if (days === -1) return t('dates.yesterday');
  return shortDay(localDay(day), now);
}

/**
 * «2 декабря 2026» (`year: 'always'`), or «2 декабря» with the year only when it isn't `now`'s
 * (`year: now`). Without the «г.» Intl adds.
 */
export function longDay(day: Date, year: 'always' | Date): string {
  const withYear = year === 'always' || day.getFullYear() !== year.getFullYear();
  return new Intl.DateTimeFormat('ru', {
    day: 'numeric',
    month: 'long',
    ...(withYear && { year: 'numeric' }),
  })
    .formatToParts(day)
    .filter(({ type }) => type === 'day' || type === 'month' || type === 'year')
    .map(({ value }) => value)
    .join(' ');
}

/** The day `date` is on, written `YYYY-MM-DD` (its local calendar day). */
export function dayOf(date: Date): string {
  const month = String(date.getMonth() + 1).padStart(2, '0');
  const day = String(date.getDate()).padStart(2, '0');
  return `${String(date.getFullYear())}-${month}-${day}`;
}

/** The day `days` days after `day` (before it when negative), both `YYYY-MM-DD`. */
export function addDays(day: string, days: number): string {
  const { year, month, day: date } = dayParts(day);
  return dayOf(new Date(year, month - 1, date + days));
}

/**
 * The same day `years` years after `day` (before it when negative), both `YYYY-MM-DD`; 29 February
 * is the 28th in a year without one, as the server counts.
 */
export function addYears(day: string, years: number): string {
  const { year, month, day: date } = dayParts(day);
  const lastOfMonth = new Date(year + years, month, 0).getDate();
  return dayOf(new Date(year + years, month - 1, Math.min(date, lastOfMonth)));
}

/** A day of the week by its ISO number, Monday (1) to Sunday (7). */
export type Weekday = 1 | 2 | 3 | 4 | 5 | 6 | 7;

/** The weekday of `day` (`YYYY-MM-DD`). */
export function weekdayOf(day: string): Weekday {
  // getDay(): 0 is Sunday.
  return ([7, 1, 2, 3, 4, 5, 6] as const)[localDay(day).getDay()] ?? 7;
}

/** The time of day `date` is at, written `HH:MM` (local time). */
export function timeOf(date: Date): string {
  const hours = String(date.getHours()).padStart(2, '0');
  const minutes = String(date.getMinutes()).padStart(2, '0');
  return `${hours}:${minutes}`;
}

/**
 * A moment's day and time on this device, to interpolate into a message such as «{{day}} в
 * {{time}}»: the day by `dayText` («Сегодня», «12 дек.»), the time `HH:MM`.
 */
export function dayAndTime(t: TFunction, moment: Date, now: Date): { day: string; time: string } {
  return { day: dayText(t, dayOf(moment), now), time: timeOf(moment) };
}

// Months written `YYYY-MM` (an Area rating's, a Monthly review's): calendar months, as written.

const MONTH = /^(\d{4})-(0[1-9]|1[0-2])$/;

/** Whether `text` is a month written `YYYY-MM`. */
export function isMonth(text: string): boolean {
  return MONTH.test(text);
}

/** The month `date` is in, written `YYYY-MM` (its local calendar month). */
export function monthOf(date: Date): string {
  return `${String(date.getFullYear())}-${String(date.getMonth() + 1).padStart(2, '0')}`;
}

/** The first day of `month` (`YYYY-MM`) at its local midnight. */
function firstDayOf(month: string): Date {
  return localDay(`${month}-01`);
}

/** The month before `month` (`YYYY-MM`), across a year boundary. */
export function previousMonth(month: string): string {
  const first = firstDayOf(month);
  return monthOf(new Date(first.getFullYear(), first.getMonth() - 1, 1));
}

/** «ноябрь»: the month's name, as it stands alone. */
export function monthName(month: string): string {
  return new Intl.DateTimeFormat('ru', { month: 'long' }).format(firstDayOf(month));
}

/** «ноябрь 2026»: the month's name and its year, without the «г.» Intl adds. */
export function monthAndYear(month: string): string {
  return `${monthName(month)} ${String(firstDayOf(month).getFullYear())}`;
}

/**
 * An ISO-8601 UTC time that sorts as text: the server prints 0, 3, 6 or 9 fraction digits
 * (`…:00Z`, `…:00.123Z`, `…:00.123456Z`), so the fraction is padded to 9.
 */
export function sortableTime(time: string): string;
export function sortableTime(time: string | undefined): string | undefined;
export function sortableTime(time: string | undefined): string | undefined {
  if (time === undefined) return undefined;
  const [, seconds = time, fraction = ''] = /^(.*?)(?:\.(\d+))?Z$/.exec(time) ?? [];
  return `${seconds}.${fraction.padEnd(9, '0')}Z`;
}
