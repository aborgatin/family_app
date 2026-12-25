import type { TFunction } from 'i18next';
import type { Weekday } from '@/shared/dates';

export type { Weekday };

/** The days of the week, Monday first: the ISO number and the key of the name in `ru.json` › `ui`. */
export const WEEKDAYS = [
  { number: 1, key: 'monday' },
  { number: 2, key: 'tuesday' },
  { number: 3, key: 'wednesday' },
  { number: 4, key: 'thursday' },
  { number: 5, key: 'friday' },
  { number: 6, key: 'saturday' },
  { number: 7, key: 'sunday' },
] as const satisfies readonly { number: Weekday; key: string }[];

/** Weekdays in a line of text, «пн, ср, пт», Monday first; empty for none. */
export function weekdaysText(t: TFunction, weekdays: readonly Weekday[]): string {
  return WEEKDAYS.filter(({ number }) => weekdays.includes(number))
    .map(({ key }) => t(`ui.weekdaysShort.${key}`).toLowerCase())
    .join(', ');
}
