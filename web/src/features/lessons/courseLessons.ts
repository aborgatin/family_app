import { addDays, weekdayOf } from '@/shared/dates';
import type { Course, CoursePayment, CourseSchedule } from './courseRows';

/*
 * The Lessons of a Course and its count of paid ones left (GLOSSARY "Lessons"), computed from its
 * records and today's date, never stored (ADR-0017). Pure: whoever calls says what day it is. The
 * example cases `cases/courseLessons.json` are for the server's copy of the rule too.
 */

/** What the rule reads of a schedule version. */
type ScheduleVersion = Pick<CourseSchedule, 'appliesFrom' | 'weekdays'>;

/** What is stored of one Course that its Lessons and its count come from. */
export interface CourseRecords extends Pick<Course, 'firstDay' | 'alreadyPaid'> {
  /** The versions of its schedule, in any order. */
  schedules: readonly ScheduleVersion[];
  /** Its Payments, in any order. */
  payments: readonly Pick<CoursePayment, 'lessons'>[];
}

/** One Lesson of a Course. */
export interface Lesson {
  /** `YYYY-MM-DD`. */
  day: string;
}

/** What `courseLessons` works out of a Course on a day. */
export interface CourseLessons {
  /** Paid Lessons left; below zero is a debt. */
  left: number;
  /** The nearest Lessons whose day isn't over, today's first; at most `NEXT_LESSONS`. */
  next: Lesson[];
  /** The Lessons whose day is over, newest first. */
  past: Lesson[];
}

/** How many of the next Lessons are given. */
const NEXT_LESSONS = 3;

/** The Lessons of a Course as they stand on the day `today` (`YYYY-MM-DD`). */
export function courseLessons(course: CourseRecords, today: string): CourseLessons {
  const past: Lesson[] = [];
  const next: Lesson[] = [];
  for (const day of scheduledDays(course)) {
    if (day < today) past.unshift({ day });
    else next.push({ day });
    if (next.length === NEXT_LESSONS) break;
  }
  const paid = course.payments.reduce((sum, { lessons }) => sum + lessons, course.alreadyPaid);
  return { left: paid - past.length, next, past };
}

/**
 * The days with a Lesson by the schedule, from the Course's first day on: without end, unless the
 * last version has no weekdays.
 */
function* scheduledDays({ firstDay, schedules }: CourseRecords): Generator<string> {
  const versions = byDay(schedules);
  const last = versions.at(-1);
  for (let day = firstDay; ; day = addDays(day, 1)) {
    const version = inForce(versions, day);
    if (version === undefined || (version === last && version.weekdays.length === 0)) return;
    if (version.weekdays.includes(weekdayOf(day))) yield day;
  }
}

/**
 * The version in force on `day`: the latest that applies by then. Before the first one's day (made
 * on a device whose calendar is a day ahead) it is that first one; `undefined` without any.
 */
export function scheduleOn<Version extends ScheduleVersion>(
  versions: readonly Version[],
  day: string,
): Version | undefined {
  return inForce(byDay(versions), day);
}

function byDay<Version extends ScheduleVersion>(versions: readonly Version[]): Version[] {
  return [...versions].sort((a, b) => (a.appliesFrom < b.appliesFrom ? -1 : 1));
}

/** `scheduleOn` for versions already in the order of their days. */
function inForce<Version extends ScheduleVersion>(
  versions: readonly Version[],
  day: string,
): Version | undefined {
  return versions.filter(({ appliesFrom }) => appliesFrom <= day).at(-1) ?? versions[0];
}
