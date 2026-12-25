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

/** What finishing a Course does to its rows. */
export interface Finishing {
  /** Its last day with Lessons. */
  finishedDay: string;
  /** No weekdays from the day after on. */
  schedule: ScheduleChange;
  /** The changes to Lessons of later days, which go. */
  removedChanges: readonly LessonChange[];
  /**
   * The Lessons of days up to the last one that were moved past it: cancelled on their own days.
   * Without their change they would count as held there.
   */
  notHeld: readonly (LessonChange & { scheduledDay: string })[];
}

/** Finishes the Course on the day `today`, whose Lesson still counts. */
export function finishing(course: FinishedOrNot, today: string): Finishing {
  const finishedDay = earliestScheduleDay(course, today);
  const later = course.changes.filter(({ day }) => day > finishedDay);
  const isNotHeld = (change: LessonChange): change is LessonChange & { scheduledDay: string } =>
    change.scheduledDay !== null && change.scheduledDay <= finishedDay;
  return {
    finishedDay,
    schedule: scheduleChange(
      course.schedules,
      undefined,
      { appliesFrom: addDays(finishedDay, 1), weekdays: [] },
      finishedDay,
    ),
    removedChanges: later.filter((change) => !isNotHeld(change)),
    notHeld: later.filter(isNotHeld),
  };
}

/** What resuming a finished Course does to its rows. */
export interface Resuming {
  resumedDay: string;
  /** The weekdays it had, from that day on. */
  schedule: ScheduleChange;
  /** The Breaks that day is in: over the day before. */
  endedBreaks: readonly { id: string; lastDay: string }[];
  /** Those that begin on that day: they go, or no day would be left to them. */
  removedBreaks: readonly CourseBreak[];
}

/** Resumes the Course on the day `today`: it has Lessons again from then on. */
export function resuming(course: FinishedOrNot, today: string): Resuming {
  const resumedDay = earliestScheduleDay(course, today);
  const breaks = course.breaks.filter((days) => isInBreak(days, resumedDay));
  return {
    resumedDay,
    schedule: scheduleChange(
      course.schedules,
      undefined,
      { appliesFrom: resumedDay, weekdays: course.weekdays },
      resumedDay,
    ),
    endedBreaks: breaks
      .filter(({ firstDay }) => firstDay < resumedDay)
      .map(({ id }) => ({ id, lastDay: addDays(resumedDay, -1) })),
    removedBreaks: breaks.filter(({ firstDay }) => firstDay === resumedDay),
  };
}
