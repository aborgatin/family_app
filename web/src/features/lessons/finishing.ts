import { addDays } from '@/shared/dates';
import type { Weekday } from '@/shared/ui';
import { isInBreak } from './courseLessons';
import type { CourseBreak, CourseSchedule, LessonChange } from './courseRows';
import { earliestScheduleDay } from './lessonLimits';
import { scheduleChange, type ScheduleChange } from './scheduleChange';

/** What finishing and resuming read of a Course. */
interface FinishedOrNot {
  firstDay: string;
  /** Those of the schedule in force, or of a finished Course those it had on its last day. */
  weekdays: readonly Weekday[];
  schedules: readonly CourseSchedule[];
  changes: readonly LessonChange[];
  breaks: readonly CourseBreak[];
}

/** The changes to Lessons after a finished Course's last day. */
export interface LateChanges {
  /** Those of Lessons of later days, which go. */
  removedChanges: readonly LessonChange[];
  /**
   * The Lessons of days up to the last one that were moved past it: cancelled on their own days.
   * Without their change they would count as held there.
   */
  notHeld: readonly (LessonChange & { scheduledDay: string })[];
}

/** What finishing a Course does to its rows. */
export interface Finishing extends LateChanges {
  /** Its last day with Lessons. */
  finishedDay: string;
  /** No weekdays from the day after on. */
  schedule: ScheduleChange;
}

/** Finishes the Course on the day `today`, whose Lesson still counts. */
export function finishing(course: FinishedOrNot, today: string): Finishing {
  const finishedDay = earliestScheduleDay(course, today);
  return {
    finishedDay,
    schedule: scheduleChange(
      course.schedules,
      undefined,
      { appliesFrom: addDays(finishedDay, 1), weekdays: [] },
      finishedDay,
    ),
    ...lateChanges(course.changes, finishedDay),
  };
}

function lateChanges(changes: readonly LessonChange[], finishedDay: string): LateChanges {
  const late = changes.filter(({ day }) => day > finishedDay);
  const isNotHeld = (change: LessonChange): change is LessonChange & { scheduledDay: string } =>
    change.scheduledDay !== null && change.scheduledDay <= finishedDay;
  return {
    removedChanges: late.filter((change) => !isNotHeld(change)),
    notHeld: late.filter(isNotHeld),
  };
}

/**
 * What resuming a finished Course does to its rows. What finishing removes may be there again: the
 * other Member's device wrote it before it knew. It goes now, or it would count from here on.
 */
export interface Resuming extends LateChanges {
  resumedDay: string;
  /** No weekdays between the last day and the resumption: written as of that last day. */
  between: ScheduleChange;
  /** The weekdays it had, from the day it is resumed on. */
  schedule: ScheduleChange;
  /** The Breaks that day is in: over the day before. */
  endedBreaks: readonly { id: string; lastDay: string }[];
  /** Those that begin on that day: they go, or no day would be left to them. */
  removedBreaks: readonly CourseBreak[];
}

/**
 * Resumes the Course finished on `finishedDay` on the day `today`: it has Lessons again from then
 * on. Resumed on its last day it goes on as if never finished, a Break it is in too.
 */
export function resuming(course: FinishedOrNot, finishedDay: string, today: string): Resuming {
  const resumedDay = earliestScheduleDay(course, today);
  const breaks =
    resumedDay > finishedDay ? course.breaks.filter((days) => isInBreak(days, resumedDay)) : [];
  return {
    resumedDay,
    ...resumedSchedule(course, finishedDay, resumedDay),
    ...lateChanges(course.changes, finishedDay),
    endedBreaks: breaks
      .filter(({ firstDay }) => firstDay < resumedDay)
      .map(({ id }) => ({ id, lastDay: addDays(resumedDay, -1) })),
    removedBreaks: breaks.filter(({ firstDay }) => firstDay === resumedDay),
  };
}

function resumedSchedule(
  { schedules, weekdays }: FinishedOrNot,
  finishedDay: string,
  resumedDay: string,
): Pick<Resuming, 'between' | 'schedule'> {
  const dayAfter = addDays(finishedDay, 1);
  const later = schedules.filter(({ appliesFrom }) => appliesFrom > finishedDay);
  // The weekdays of the last day go on by themselves when no day is left out, or there are none.
  const goesOn = resumedDay <= finishedDay || weekdays.length === 0;
  const kept = goesOn ? [] : [dayAfter, resumedDay];
  const isEmptied = later.some(
    (version) => version.appliesFrom === dayAfter && version.weekdays.length === 0,
  );
  return {
    between: {
      remove: later.map(({ appliesFrom }) => appliesFrom).filter((day) => !kept.includes(day)),
      ...(!goesOn &&
        resumedDay > dayAfter &&
        !isEmptied && { write: { appliesFrom: dayAfter, weekdays: [] } }),
    },
    schedule: { remove: [], ...(!goesOn && { write: { appliesFrom: resumedDay, weekdays } }) },
  };
}
