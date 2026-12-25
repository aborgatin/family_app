import type { Weekday } from '@/shared/ui';
import { scheduleOn } from './courseLessons';
import type { CourseSchedule } from './courseRows';

/** Weekdays from a day on (`YYYY-MM-DD`). */
export interface ScheduleFrom {
  appliesFrom: string;
  weekdays: readonly Weekday[];
}

/** What saving a schedule does to a Course's versions. */
export interface ScheduleChange {
  /** The version to write, replacing one from the same day; none when the one in force goes on. */
  write?: ScheduleFrom;
  /** The days of the versions still to come that go. */
  remove: string[];
}

/** A Course's last schedule version, the one «Изменить» shows. */
export function lastSchedule(versions: readonly CourseSchedule[]): CourseSchedule | undefined {
  return [...versions].sort((a, b) => (a.appliesFrom < b.appliesFrom ? 1 : -1))[0];
}

/**
 * Saves `chosen` on the day `today`: no version stays after its day, nor the one still to come that
 * was shown (`shownDay`), which moves. The weekdays in force today again need no version: all
 * still to come go. A version that already applied always stays (ADR-0017).
 */
export function scheduleChange(
  versions: readonly CourseSchedule[],
  shownDay: string | undefined,
  chosen: ScheduleFrom,
  today: string,
): ScheduleChange {
  const inForce = scheduleOn(versions, today);
  const toCome = versions
    .filter((version) => version.appliesFrom > today && version !== inForce)
    .map(({ appliesFrom }) => appliesFrom);
  if (sameWeekdays(chosen.weekdays, inForce?.weekdays ?? [])) return { remove: toCome };
  return {
    write: chosen,
    remove: toCome.filter(
      (day) => day > chosen.appliesFrom || (day === shownDay && day !== chosen.appliesFrom),
    ),
  };
}

/** Whether both are the same days; both are in order, Monday first. */
export function sameWeekdays(a: readonly Weekday[], b: readonly Weekday[]): boolean {
  return a.join() === b.join();
}
