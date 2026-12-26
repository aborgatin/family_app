import { addDays, weekdayOf } from '@/shared/dates';
import type {
  Course,
  CourseBreak,
  CoursePayment,
  CourseSchedule,
  DueAt,
  LessonChange,
} from './courseRows';

/*
 * The Lessons of a Course and its count of paid ones left (GLOSSARY "Lessons"), computed from its
 * records and today's date, never stored (ADR-0017). Pure: whoever calls says what day it is. The
 * example cases `cases/courseLessons.json` are run by the server's copy too (`LessonsRule`).
 */

/** What the rule reads of a schedule version. */
type ScheduleVersion = Pick<CourseSchedule, 'appliesFrom' | 'weekdays'>;

/** What the rule reads of a Break: its days. */
type BreakDays = Pick<CourseBreak, 'firstDay' | 'lastDay'>;

/** What is stored of one Course that its Lessons and its count come from. */
export interface CourseRecords extends Pick<
  Course,
  'firstDay' | 'finishedDay' | 'resumedDay' | 'alreadyPaid' | 'dueAt'
> {
  /** The versions of its schedule, in any order. */
  schedules: readonly ScheduleVersion[];
  /** Its Breaks, the ended ones too, in any order. */
  breaks: readonly BreakDays[];
  /** Its Payments, in any order. */
  payments: readonly Pick<CoursePayment, 'lessons' | 'paidDay'>[];
  /** Its cancelled, moved and added Lessons, in any order. */
  changes: readonly ChangeRecord[];
}

/** What the rule reads of a change: only an added Lesson's `id`. */
type ChangeRecord =
  | (Omit<LessonChange, 'id' | 'courseId' | 'scheduledDay'> & { scheduledDay: string })
  | (Omit<LessonChange, 'courseId' | 'scheduledDay'> & { scheduledDay: null });

/** One Lesson of a Course; with only its `day` it goes as scheduled. */
export interface Lesson {
  /** The day it is on, `YYYY-MM-DD`. Two Lessons may share one: `lessonKey` tells them apart. */
  day: string;
  /** The scheduled day of a Lesson moved to another one. */
  movedFrom?: string;
  /** The id of an added Lesson (its `lesson_change`). */
  addedId?: string;
  /** It doesn't take place. */
  cancelled?: true;
  /** Cancelled, it uses up a paid Lesson all the same. */
  stillCounts?: true;
}

/** What `courseLessons` works out of a Course on a day. */
export interface CourseLessons {
  /** Paid Lessons left; below zero is a debt. */
  left: number;
  /**
   * The Lessons whose day isn't over, today's first: the nearest `NEXT_LESSONS`, and after them
   * every cancelled, moved or added one.
   */
  next: Lesson[];
  /** The Lessons whose day is over, newest first. */
  past: Lesson[];
}

/** How many of the next Lessons are given, whatever they are. */
const NEXT_LESSONS = 3;

/**
 * The Lessons of a Course as they stand on the day `today` (`YYYY-MM-DD`). A finished one has none
 * after its last day, whatever another device wrote for later days before it knew.
 */
export function courseLessons(course: CourseRecords, today: string): CourseLessons {
  const lessons = lessonsUpTo(course, today, NEXT_LESSONS);
  const past = lessons.filter(({ day }) => day < today).reverse();
  const next = nearest(
    lessons.filter(({ day }) => day >= today),
    NEXT_LESSONS,
  );
  const paid = course.payments.reduce((sum, { lessons }) => sum + lessons, course.alreadyPaid);
  return { left: paid - past.filter(usesUpOne).length, next, past };
}

/** A Lesson still to come, and whether the paid Lessons left reach it. */
export interface UpcomingLesson {
  lesson: Lesson;
  /** It takes place, and one of the paid Lessons left is for it. */
  paid: boolean;
}

/**
 * The same next Lessons as `courseLessons` gives, the nearest `count` of them, each with whether it
 * is paid for: the paid ones left go to the Lessons that use one up, today's first. `more` says
 * whether a higher `count` would give further Lessons.
 */
export function upcomingLessons(
  course: CourseRecords,
  today: string,
  count: number,
): { lessons: UpcomingLesson[]; more: boolean } {
  // Every Lesson up to the last changed one, so that none between two is left uncounted.
  const lastChanged = course.changes.reduce((last, { day }) => (day > last ? day : last), '');
  const toCome = lessonsUpTo(course, today, count + 1, lastChanged).filter(
    ({ day }) => day >= today,
  );
  let { left } = courseLessons(course, today);
  const withPaid = toCome.map((lesson) => {
    const paid = left > 0 && lesson.cancelled !== true;
    if (usesUpOne(lesson)) left -= 1;
    return { lesson, paid };
  });
  const shown = new Set(nearest(toCome, count));
  return {
    lessons: withPaid.filter(({ lesson }) => shown.has(lesson)),
    more: toCome.slice(count).some((lesson) => !isChanged(lesson)),
  };
}

/** The nearest `count` of the Lessons to come, and every changed one after them. */
function nearest(toCome: readonly Lesson[], count: number): Lesson[] {
  return toCome.filter((lesson, index) => index < count || isChanged(lesson));
}

/**
 * The past Lessons and the ones to come, in order: every changed one, and the schedule's up to the
 * `count`th still to come, but no earlier than the day `through`.
 */
function lessonsUpTo(course: CourseRecords, today: string, count: number, through = ''): Lesson[] {
  const changes = course.changes.filter((change) => isKept(course, change));
  const changedDays = new Set(changes.map(({ scheduledDay }) => scheduledDay));

  const { finishedDay } = course;
  const isAfterLast = (day: string) => finishedDay !== null && day > finishedDay;
  const scheduled: Lesson[] = [];
  let toCome = 0;
  for (const day of scheduledDays(course)) {
    if (isAfterLast(day)) break;
    if (changedDays.has(day)) continue;
    scheduled.push({ day });
    if (day >= today) toCome += 1;
    if (toCome >= count && day >= through) break;
  }
  return [...scheduled, ...changes.map(changedLesson).filter(({ day }) => !isAfterLast(day))].sort(
    inOrder,
  );
}

/** At how many paid Lessons left a Course is due a Payment, or fewer, by its `dueAt`. */
export const DUE_AT_LEFT: Record<DueAt, number> = { FIRST_UNPAID: 0, LAST_PAID: 1 };

/**
 * Whether the Course is due a Payment on the day `today` (GLOSSARY "Due a Payment"); `lessons` are
 * its `courseLessons` of that day. The latest Lesson that isn't cancelled, today's or a past one,
 * decides: how many paid ones were left on its morning, and that no Payment is dated that day or
 * later. One before the end of a Break or before the Course was resumed no longer does.
 */
export function isDue(course: CourseRecords, lessons: CourseLessons, today: string): boolean {
  const { finishedDay, resumedDay, dueAt, breaks, payments } = course;
  if (finishedDay !== null || breaks.some((days) => isInBreak(days, today))) return false;

  const { left, next, past } = lessons;
  const latest = [...next.filter(({ day }) => day === today), ...past].find(
    ({ cancelled }) => cancelled !== true,
  )?.day;
  if (latest === undefined || (resumedDay !== null && latest < resumedDay)) return false;
  const isBeforeBreakEnd = breaks.some(
    ({ lastDay }) => lastDay !== null && lastDay < today && latest <= lastDay,
  );
  if (isBeforeBreakEnd || payments.some(({ paidDay }) => paidDay >= latest)) return false;

  const usedSince = past.filter((lesson) => lesson.day >= latest && usesUpOne(lesson)).length;
  return left + usedSince <= DUE_AT_LEFT[dueAt];
}

/** Whether the Lesson uses up a paid one once its day is over. */
export function usesUpOne({ cancelled, stillCounts }: Lesson): boolean {
  return cancelled !== true || stillCounts === true;
}

/** What names the Lesson among its Course's, on whatever day: its scheduled day or its id. */
export function lessonKey({ day, movedFrom, addedId }: Lesson): string {
  return addedId ?? movedFrom ?? day;
}

/** The Lesson as its change makes it. One moved back to its own day is an ordinary one again. */
function changedLesson(change: ChangeRecord): Lesson {
  const { scheduledDay, day, cancelled, stillCounts } = change;
  return {
    day,
    ...(scheduledDay === null
      ? { addedId: change.id }
      : scheduledDay !== day && { movedFrom: scheduledDay }),
    ...(cancelled && { cancelled }),
    ...(cancelled && stillCounts && { stillCounts }),
  };
}

/** Whether it differs from the schedule: cancelled, moved or added. */
export function isChanged({ movedFrom, addedId, cancelled }: Lesson): boolean {
  return movedFrom !== undefined || addedId !== undefined || cancelled === true;
}

/**
 * By day; on one day the scheduled Lesson, then the moved ones by their scheduled day, then the
 * added ones by id, so every device agrees.
 */
function inOrder(a: Lesson, b: Lesson): number {
  return (
    compare(a.day, b.day) ||
    compare(a.addedId ?? '', b.addedId ?? '') ||
    compare(a.movedFrom ?? '', b.movedFrom ?? '')
  );
}

/** Orders days, or ids, for `sort`: the earliest first. */
export function compare(a: string, b: string): number {
  return a < b ? -1 : a > b ? 1 : 0;
}

/** Whether the change is of a Lesson the Course has: an added one, or one `keepsMove` keeps. */
function isKept(course: CourseRecords, { scheduledDay, day }: ChangeRecord): boolean {
  return scheduledDay === null || keepsMove(course, scheduledDay, day);
}

/**
 * Whether the Lesson of `scheduledDay` is one of the Course's when it is on `day`: the schedule has
 * one on its scheduled day, or it was moved away before that day lost it: to a day before the
 * schedule version (or the finishing) that took the day away, or out of the Break the day is in.
 */
export function keepsMove(
  course: Pick<CourseRecords, 'firstDay' | 'schedules' | 'breaks'>,
  scheduledDay: string,
  day: string,
): boolean {
  return (
    scheduledDay >= course.firstDay &&
    hadLesson(course.schedules, scheduledDay, day) &&
    course.breaks.every((days) => !isInBreak(days, scheduledDay) || !isInBreak(days, day))
  );
}

/**
 * Whether the weekday of `scheduledDay` is in the schedule version in force on it or, for a Lesson
 * moved to an earlier `day`, in one in force between the two.
 */
function hadLesson(
  schedules: readonly ScheduleVersion[],
  scheduledDay: string,
  day: string,
): boolean {
  const versions = versionsByDay(schedules);
  const last = inForce(versions, scheduledDay);
  const first = day < scheduledDay ? inForce(versions, day) : last;
  if (first === undefined || last === undefined) return false;
  return versions
    .slice(versions.indexOf(first), versions.indexOf(last) + 1)
    .some(({ weekdays }) => weekdays.includes(weekdayOf(scheduledDay)));
}

/** Whether `day` is one of the Break's: from its first to its last, both included, if it has one. */
export function isInBreak({ firstDay, lastDay }: BreakDays, day: string): boolean {
  return firstDay <= day && (lastDay === null || day <= lastDay);
}

/** The Break that isn't over on `today`, the nearest if there are two (made on two devices). */
export function currentBreak<Break extends BreakDays>(
  breaks: readonly Break[],
  today: string,
): Break | undefined {
  return breaks
    .filter((days) => !isOver(days, today))
    .sort((a, b) => compare(a.firstDay, b.firstDay))[0];
}

/** A Break with a last day, which `endedBreaks` found over. */
export type Ended<Break extends BreakDays> = Break & { lastDay: string };

/** The Breaks that are over on `today`, the ones `currentBreak` never gives, in the order given. */
export function endedBreaks<Break extends BreakDays>(
  breaks: readonly Break[],
  today: string,
): Ended<Break>[] {
  return breaks.filter((days) => isOver(days, today));
}

function isOver<Break extends BreakDays>(days: Break, today: string): days is Ended<Break> {
  return days.lastDay !== null && days.lastDay < today;
}

/**
 * Whether the Course has a Lesson on `day` by its schedule: from its first day to the last one of a
 * finished Course, outside its Breaks. What a change makes of that Lesson doesn't matter.
 */
export function hasScheduledLesson(
  {
    firstDay,
    finishedDay,
    schedules,
    breaks,
  }: Pick<CourseRecords, 'firstDay' | 'finishedDay' | 'schedules' | 'breaks'>,
  day: string,
): boolean {
  return (
    day >= firstDay &&
    (finishedDay === null || day <= finishedDay) &&
    scheduleOn(schedules, day)?.weekdays.includes(weekdayOf(day)) === true &&
    !breaks.some((days) => isInBreak(days, day))
  );
}

/**
 * The days with a Lesson by the schedule and outside the Breaks, from the Course's first day on:
 * without end, unless the last version has no weekdays or a Break has no last day.
 */
function* scheduledDays({ firstDay, schedules, breaks }: CourseRecords): Generator<string> {
  const versions = versionsByDay(schedules);
  const last = versions.at(-1);
  for (let day = firstDay; ; day = addDays(day, 1)) {
    const version = inForce(versions, day);
    if (version === undefined || (version === last && version.weekdays.length === 0)) return;
    const breaksOn = breaks.filter((days) => isInBreak(days, day));
    if (breaksOn.some(({ lastDay }) => lastDay === null)) return;
    if (breaksOn.length === 0 && version.weekdays.includes(weekdayOf(day))) yield day;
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
  return inForce(versionsByDay(versions), day);
}

/** The versions in the order of their days, the last one last. */
export function versionsByDay<Version extends ScheduleVersion>(
  versions: readonly Version[],
): Version[] {
  return [...versions].sort((a, b) => compare(a.appliesFrom, b.appliesFrom));
}

/** `scheduleOn` for versions already in the order of their days. */
function inForce<Version extends ScheduleVersion>(
  versions: readonly Version[],
  day: string,
): Version | undefined {
  return versions.filter(({ appliesFrom }) => appliesFrom <= day).at(-1) ?? versions[0];
}
