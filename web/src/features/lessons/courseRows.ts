import type { TFunction } from 'i18next';
import type { Currency } from '@/shared/numbers';
import { nameBasedId } from '@/shared/sync';
import {
  iconColor,
  iconPicture,
  weekdaysText,
  type IconPicture,
  type IconValue,
  type Weekday,
} from '@/shared/ui';

/*
 * The module's synced rows, as the pull sends them, and what is read straight from them. ADR-0017:
 * the Lessons and the count of paid ones left are computed, never stored.
 */

/** Which Lesson a Payment is due at, the default first. */
export const DUE_AT = ['FIRST_UNPAID', 'LAST_PAID'] as const;
export type DueAt = (typeof DUE_AT)[number];

/** What a Member writes of a Course (GLOSSARY). */
export interface CourseDetails {
  name: string;
  /** Codes of the icon set (`iconSet.ts`): `courseIcon` shows them. */
  icon: string;
  iconColor: string;
  /** The Package: how many Lessons are usually paid for, 1–100, and for how much, if said. */
  packageLessons: number;
  packageSum: number | null;
  /** Stays chosen while there is no sum. */
  packageCurrency: Currency;
  /** Lessons paid for before the Course was created, −100–100: below zero they are owed. */
  alreadyPaid: number;
  dueAt: DueAt;
}

/** A Course: of exactly one Child or one Member, for good. */
export interface Course extends CourseDetails {
  id: string;
  memberId: string | null;
  childId: string | null;
  /** `YYYY-MM-DD`: the day it was created, by the device's calendar. */
  firstDay: string;
  /** `YYYY-MM-DD`: the last day it had Lessons on, while it is finished; `null` while it goes on. */
  finishedDay: string | null;
  /** `YYYY-MM-DD`: the day it was last resumed on; `null` for one never finished. */
  resumedDay: string | null;
}

/** A version of a Course's schedule: its weekdays, maybe none, from a day until the next one's. */
export interface CourseSchedule {
  id: string;
  courseId: string;
  /** `YYYY-MM-DD`. */
  appliesFrom: string;
  weekdays: Weekday[];
}

/** What a Member writes of a Break (GLOSSARY). */
export interface BreakDetails {
  /** `YYYY-MM-DD`: the first day without Lessons from the schedule. */
  firstDay: string;
  /** The last one; `null` while its end isn't known. */
  lastDay: string | null;
}

/** A Break of a Course. */
export interface CourseBreak extends BreakDetails {
  id: string;
  courseId: string;
}

/** What a Member writes of a Payment (GLOSSARY). */
export interface PaymentDetails {
  /** How many Lessons were paid for, 1–100. */
  lessons: number;
  /** For how much, if said, in the Payment's own currency: a changed Package leaves both. */
  sum: number | null;
  /** Stays chosen while there is no sum. */
  currency: Currency;
  /** `YYYY-MM-DD`: the day it was paid. */
  paidDay: string;
}

/** A Payment of a Course. */
export interface CoursePayment extends PaymentDetails {
  id: string;
  courseId: string;
  /** The Member who recorded it, as the server says. */
  recordedById: string;
  /** The Assistant they recorded it through («Claude»); `null` for none. */
  via: string | null;
}

/**
 * What differs from the schedule in one Lesson of a Course (ADR-0017): a scheduled one cancelled or
 * moved, or one added outside the schedule.
 */
export interface LessonChange {
  id: string;
  courseId: string;
  /** The day of the schedule whose Lesson it changes; `null` for an added one. */
  scheduledDay: string | null;
  /** `YYYY-MM-DD`: the day the Lesson is on now. */
  day: string;
  cancelled: boolean;
  /** Cancelled, it uses up a paid Lesson all the same. */
  stillCounts: boolean;
}

/** The id of the change to a scheduled Lesson: the UUID v5 of that day in its Course's id. */
export function lessonChangeId(courseId: string, scheduledDay: string): string {
  return nameBasedId(courseId, scheduledDay);
}

/** A schedule version's id: the UUID v5 of its day (`YYYY-MM-DD`) in its Course's id. */
export function scheduleId(courseId: string, appliesFrom: string): string {
  return nameBasedId(courseId, appliesFrom);
}

/** «пн, ср, пт», or «без расписания» without any weekday. */
export function scheduleText(t: TFunction, weekdays: readonly Weekday[]): string {
  return weekdays.length === 0 ? t('lessons.noSchedule') : weekdaysText(t, weekdays);
}

/** A new Course's icon until the Member picks another. */
export const DEFAULT_COURSE_ICON = {
  icon: 'study',
  color: 'blue',
} as const satisfies IconValue<IconPicture>;

/** A Course's icon to show; the default for a code this build doesn't know. */
export function courseIcon(course: Pick<Course, 'icon' | 'iconColor'>): IconValue<IconPicture> {
  return {
    icon: iconPicture(course.icon) ?? DEFAULT_COURSE_ICON.icon,
    color: iconColor(course.iconColor) ?? DEFAULT_COURSE_ICON.color,
  };
}
