import type { TFunction } from 'i18next';
import { dayText, localMoment } from '@/shared/dates';
import type { Item } from './listTypes';

// How a todo item's Due date reads and when it is overdue, by the device's clock and time zone:
// the Due date is a wall-clock day and time, the same on every device.

/**
 * An Item's Due date as its row shows it: the day (`dayText`: «Сегодня», «15 нояб.») and, when it has one, the time («15 нояб.,
 * 15:00»); `undefined` without a Due date.
 */
export function dueDateText(
  t: TFunction,
  item: Pick<Item, 'dueDate' | 'dueTime'>,
  now: Date,
): string | undefined {
  if (item.dueDate == null) return undefined;
  const day = dayText(t, item.dueDate, now);
  return item.dueTime == null ? day : t('lists.due.dayAndTime', { day, time: item.dueTime });
}

/**
 * Whether the Due date has passed on the device's clock: one with a time once that time passes,
 * one without from the next day.
 */
export function isOverdue(item: Pick<Item, 'dueDate' | 'dueTime'>, now: Date): boolean {
  if (item.dueDate == null) return false;
  // Without a time, the end of the day.
  const due = localMoment(item.dueDate, item.dueTime ?? '24:00');
  // Date-only: overdue from the next day's midnight on; timed: after its minute has come.
  return item.dueTime == null ? now >= due : now > due;
}
