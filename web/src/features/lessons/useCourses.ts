import { useCallback, useMemo } from 'react';
import { useSession } from '@/features/auth';
import { useChildren } from '@/features/children';
import { useNow } from '@/shared/clock';
import { dayOf } from '@/shared/dates';
import {
  byId,
  deleteRow,
  upsertRow,
  upsertRows,
  useRows,
  useTablePulled,
  writeRows,
  type LocalLoad,
  type RowDelete,
  type RowWrite,
} from '@/shared/sync';
import { compareNames } from '@/shared/text';
import type { Weekday } from '@/shared/ui';
import {
  lessonChangeId,
  scheduleId,
  type BreakDetails,
  type Course,
  type CourseBreak,
  type CourseDetails,
  type CoursePayment,
  type CourseSchedule,
  type LessonChange,
  type PaymentDetails,
} from './courseRows';
import {
  courseLessons,
  currentBreak,
  endedBreaks,
  hasScheduledLesson,
  isChanged,
  isDue,
  keepsMove,
  scheduleOn,
  type CourseLessons,
  type Ended,
  type Lesson,
} from './courseLessons';
import { finishing, resuming, type LateChanges } from './finishing';
import type { ScheduleChange, ScheduleFrom } from './scheduleChange';

/** Whose a new Course is: a Child or the Member themselves. */
export type CoursePerson = { childId: string } | { memberId: string };

/** A new Course as «Новое занятие» saves it. */
export interface NewCourse extends CourseDetails {
  person: CoursePerson;
  weekdays: readonly Weekday[];
}

/** What «Изменить» saves: the fields changed there and what becomes of the schedule versions. */
export interface CourseChanges {
  details: Partial<Omit<CourseDetails, 'alreadyPaid'>>;
  schedule?: ScheduleChange;
}

/** A Course with what its screens show besides its own fields. */
export interface ShownCourse extends Course {
  /** The weekdays of the schedule in force today, of a finished Course on its last day. */
  weekdays: readonly Weekday[];
  /** All the versions of its schedule, in no order. */
  schedules: readonly CourseSchedule[];
  /** Its count of paid Lessons left, its next and past Lessons, as they stand today. */
  standing: CourseLessons;
  /** Its Payments, in no particular order. */
  payments: readonly CoursePayment[];
  /** Its cancelled, moved and added Lessons as they are stored, in no particular order. */
  changes: readonly LessonChange[];
  /** Its Breaks, the ended ones too, in no particular order. */
  breaks: readonly CourseBreak[];
  /** The Break that isn't over, today's or one still to come, if any; none of a finished Course. */
  currentBreak: CourseBreak | undefined;
  /** The Breaks that are over, of a finished Course too, in no particular order. */
  endedBreaks: readonly Ended<CourseBreak>[];
}

/** What a Member says of a Lesson in its sheet. */
export type LessonOutcome =
  /**
   * It takes place, or did: a scheduled one on its scheduled day, or, moved from a day that has no
   * Lesson any more, on the day it is on; an added one on its own.
   */
  | { kind: 'held' }
  /**
   * To another day. From a day that has no Lesson any more it becomes an added one there when the
   * rule would drop the move (`keepsMove`).
   */
  | { kind: 'moved'; day: string }
  /** It doesn't take place on the day it is on; `stillCounts`: it uses up a paid one all the same. */
  | { kind: 'cancelled'; stillCounts: boolean };

/** The Courses of one person; `child` is `undefined` for the Member's own. */
export interface CourseGroup {
  child: { id: string; name: string } | undefined;
  /** By name; never empty. */
  courses: ShownCourse[];
}

/** A Course to show by itself; `child` is `undefined` for the Member's own. */
export interface DueCourse {
  child: CourseGroup['child'];
  course: ShownCourse;
}

/** A new Course's id, made on the device (S3) once when its sheet opens. */
export function newCourseId(): string {
  return crypto.randomUUID();
}

/** A new Payment's id, made on the device (S3) once when its sheet opens. */
export function newPaymentId(): string {
  return crypto.randomUUID();
}

/** A new Break's id, made on the device (S3) once when its sheet opens. */
export function newBreakId(): string {
  return crypto.randomUUID();
}

/** An added Lesson's id, made on the device (S3) once when its sheet opens. */
export function newLessonId(): string {
  return crypto.randomUUID();
}

/** What is stored of a Lesson added on `day`. */
function addedLesson(courseId: string, day: string) {
  return { courseId, scheduledDay: null, day, cancelled: false, stillCounts: false };
}

/**
 * The Courses the Member sees (the pull never brings the other Member's own): the only data access
 * of this feature. It reads the local store and writes through the Outbox (S4), so it works the
 * same offline. A Course whose Child is gone is left out: the server deletes it with the Child.
 *
 * - `load`: the current Courses by person, the Children in Home's order, those without a Course left
 *   out, then the Member's own. `loading` until the first local read, and while there are none and no
 *   pull has brought them yet (a new device, an app just updated);
 * - `finished`: the finished ones, the same way, `loading` as `load` is; they are nowhere in `load`,
 *   so no screen shows one by accident;
 * - `due`: those due a Payment today (`isDue`), in the order of `load`; `undefined` only until the
 *   first local read, never while waiting for a pull;
 * - `create(id, course)`: adds a Course from today with the first version of its schedule;
 * - `save(id, changes)`: changes a Course and the versions of its schedule (`scheduleChange`), in
 *   one step;
 * - `finish(course)`: finishes it after today, `resume(course)` resumes it from today, each in one
 *   step (`finishing.ts`);
 * - `remove(id)`: deletes it; the server deletes all that belongs to it, and the pull that follows
 *   takes that off the device (`DEPENDENT_TABLES`);
 * - `recordPayment(id, courseId, details)`: adds a Payment, recorded by the Member here until the
 *   server says so; `correctPayment(id, details)` sends what differs, `deletePayment(id)` deletes;
 * - `changeLesson(course, lesson, outcome)`: cancels or moves a Lesson, or undoes that;
 *   `addLesson(id, courseId, day)` adds one outside the schedule, `deleteLesson(id)` deletes it;
 * - `saveBreak(id, courseId, days)`: adds a Break or changes its days, `deleteBreak(id)` deletes it.
 */
export function useCourses() {
  const memberId = useSession().session.member?.id;
  const children = useChildren().load;
  const courses = useRows('course') as Course[] | undefined;
  const schedules = useRows('course_schedule') as CourseSchedule[] | undefined;
  const payments = useRows('course_payment') as CoursePayment[] | undefined;
  const changes = useRows('lesson_change') as LessonChange[] | undefined;
  const breaks = useRows('course_break') as CourseBreak[] | undefined;
  const pulled = useTablePulled('course');
  const today = dayOf(useNow());

  const { load, finished, due } = useMemo<{
    load: LocalLoad<CourseGroup>;
    finished: LocalLoad<CourseGroup>;
    due: DueCourse[] | undefined;
  }>(() => {
    if (
      courses === undefined ||
      schedules === undefined ||
      payments === undefined ||
      changes === undefined ||
      breaks === undefined ||
      children.status === 'loading'
    ) {
      return { load: { status: 'loading' }, finished: { status: 'loading' }, due: undefined };
    }
    const shown = (belongs: (course: Course) => boolean): ShownCourse[] =>
      courses
        .filter(belongs)
        .map((course) => {
          const versions = schedules.filter(({ courseId }) => courseId === course.id);
          const coursePayments = payments.filter(({ courseId }) => courseId === course.id);
          const courseBreaks = breaks.filter(({ courseId }) => courseId === course.id);
          const courseChanges = changes.filter(({ courseId }) => courseId === course.id);
          return {
            ...course,
            schedules: versions,
            weekdays: scheduleOn(versions, course.finishedDay ?? today)?.weekdays ?? [],
            standing: courseLessons(
              {
                ...course,
                schedules: versions,
                payments: coursePayments,
                breaks: courseBreaks,
                changes: courseChanges,
              },
              today,
            ),
            payments: coursePayments,
            changes: courseChanges,
            breaks: courseBreaks,
            currentBreak:
              course.finishedDay === null ? currentBreak(courseBreaks, today) : undefined,
            endedBreaks: endedBreaks(courseBreaks, today),
          };
        })
        .sort((a, b) => compareNames(a.name, b.name) || byId(a, b));
    const everyone = [
      ...children.value.map((child) => ({
        child,
        courses: shown(({ childId }) => childId === child.id),
      })),
      { child: undefined, courses: shown((course) => course.memberId === memberId) },
    ];
    const those = (isFinished: boolean): LocalLoad<CourseGroup> => ({
      status: 'ready',
      value: everyone
        .map(({ child, courses }) => ({
          child,
          courses: courses.filter(({ finishedDay }) => (finishedDay !== null) === isFinished),
        }))
        .filter((group) => group.courses.length > 0),
    });
    if (pulled !== true && everyone.every((group) => group.courses.length === 0)) {
      return { load: { status: 'loading' }, finished: { status: 'loading' }, due: [] };
    }
    const due = everyone.flatMap(({ child, courses }) =>
      courses
        .filter((course) => isDue(course, course.standing, today))
        .map((course) => ({ child, course })),
    );
    return { load: those(false), finished: those(true), due };
  }, [courses, schedules, payments, changes, breaks, children, pulled, today, memberId]);

  const create = useCallback((id: string, { person, weekdays, ...details }: NewCourse) => {
    const firstDay = dayOf(new Date());
    return upsertRows([
      {
        table: 'course',
        id,
        fields: { childId: null, memberId: null, ...person, ...details, firstDay },
        local: { finishedDay: null, resumedDay: null },
      },
      scheduleWrite(id, { appliesFrom: firstDay, weekdays }, firstDay),
    ]);
  }, []);

  const save = useCallback(
    (id: string, { details, schedule }: CourseChanges) =>
      writeRows([
        { table: 'course', id, fields: { ...details } },
        ...(schedule === undefined ? [] : scheduleRows(id, schedule)),
      ]),
    [],
  );

  const finish = useCallback((course: ShownCourse) => {
    const { finishedDay, schedule, ...late } = finishing(course, dayOf(new Date()));
    return writeRows([
      { table: 'course', id: course.id, fields: { finishedDay } },
      ...scheduleRows(course.id, schedule),
      ...lateChangeRows(late),
    ]);
  }, []);
  const resume = useCallback(async (course: ShownCourse) => {
    const { finishedDay } = course;
    // Resumed by the other Member meanwhile.
    if (finishedDay === null) return;
    const { resumedDay, between, schedule, endedBreaks, removedBreaks, ...late } = resuming(
      course,
      finishedDay,
      dayOf(new Date()),
    );
    await writeRows([
      { table: 'course', id: course.id, fields: { finishedDay: null, resumedDay } },
      ...scheduleRows(course.id, between, finishedDay),
      ...scheduleRows(course.id, schedule),
      ...lateChangeRows(late),
      ...endedBreaks.map(
        ({ id, lastDay }) => ({ table: 'course_break', id, fields: { lastDay } }) as const,
      ),
      ...removedBreaks.map(({ id }) => ({ table: 'course_break', id, delete: true }) as const),
    ]);
  }, []);

  const remove = useCallback((id: string) => deleteRow('course', id), []);

  const recordPayment = useCallback(
    (id: string, courseId: string, details: PaymentDetails) =>
      upsertRow(
        'course_payment',
        id,
        { courseId, ...details },
        { recordedById: memberId, via: null },
      ),
    [memberId],
  );
  const correctPayment = useCallback(
    (id: string, details: PaymentDetails) => upsertRow('course_payment', id, { ...details }),
    [],
  );
  const deletePayment = useCallback((id: string) => deleteRow('course_payment', id), []);

  const changeLesson = useCallback(
    async (course: ShownCourse, lesson: Lesson, outcome: LessonOutcome) => {
      const scheduledDay = lesson.addedId === undefined ? (lesson.movedFrom ?? lesson.day) : null;
      const id = lesson.addedId ?? lessonChangeId(course.id, lesson.movedFrom ?? lesson.day);
      if (
        outcome.kind === 'moved' &&
        scheduledDay !== null &&
        !keepsMove(course, scheduledDay, outcome.day)
      ) {
        // The rule would drop the move, from a day that has no Lesson any more: it is added there.
        await writeRows([
          { table: 'lesson_change', id, delete: true },
          {
            table: 'lesson_change',
            id: newLessonId(),
            fields: addedLesson(course.id, outcome.day),
          },
        ]);
        return;
      }
      // Without its change, a Lesson moved from a day that has none any more would be gone.
      const hasOwnDay =
        lesson.movedFrom === undefined || hasScheduledLesson(course, lesson.movedFrom);
      const asScheduled =
        (outcome.kind === 'held' && hasOwnDay) ||
        (outcome.kind === 'moved' && outcome.day === scheduledDay);
      if (asScheduled && scheduledDay !== null) {
        // Only what differs from the schedule is stored (ADR-0017).
        if (isChanged(lesson)) await deleteRow('lesson_change', id);
        return;
      }
      await upsertRow('lesson_change', id, {
        courseId: course.id,
        scheduledDay,
        day: outcome.kind === 'moved' ? outcome.day : lesson.day,
        cancelled: outcome.kind === 'cancelled',
        stillCounts: outcome.kind === 'cancelled' && outcome.stillCounts,
      });
    },
    [],
  );
  const addLesson = useCallback(
    (id: string, courseId: string, day: string) =>
      upsertRow('lesson_change', id, addedLesson(courseId, day)),
    [],
  );
  const deleteLesson = useCallback((id: string) => deleteRow('lesson_change', id), []);

  const saveBreak = useCallback(
    (id: string, courseId: string, { firstDay, lastDay }: BreakDetails) =>
      upsertRow('course_break', id, { courseId, firstDay, lastDay }),
    [],
  );
  const deleteBreak = useCallback((id: string) => deleteRow('course_break', id), []);

  return {
    load,
    finished,
    due,
    create,
    save,
    finish,
    resume,
    remove,
    recordPayment,
    correctPayment,
    deletePayment,
    changeLesson,
    addLesson,
    deleteLesson,
    saveBreak,
    deleteBreak,
  };
}

/** The writes and deletes of the changes to Lessons after a finished Course's last day. */
function lateChangeRows({ removedChanges, notHeld }: LateChanges): (RowWrite | RowDelete)[] {
  return [
    ...removedChanges.map(({ id }) => ({ table: 'lesson_change', id, delete: true }) as const),
    ...notHeld.map(
      ({ id, scheduledDay }) =>
        ({
          table: 'lesson_change',
          id,
          fields: { day: scheduledDay, cancelled: true, stillCounts: false },
        }) as const,
    ),
  ];
}

/** The writes and deletes a `ScheduleChange` is made of, as made on `changedOn`, today unless said. */
function scheduleRows(
  courseId: string,
  { write, remove }: ScheduleChange,
  changedOn = dayOf(new Date()),
): (RowWrite | RowDelete)[] {
  return [
    ...remove.map((day) => scheduleDelete(courseId, day, changedOn)),
    ...(write === undefined ? [] : [scheduleWrite(courseId, write, changedOn)]),
  ];
}

/**
 * The write of a Course's schedule version. The server takes no day before the one the change was
 * made on, and learns that one from `changedOn`: a push made offline may reach it days later.
 */
function scheduleWrite(
  courseId: string,
  { appliesFrom, weekdays }: ScheduleFrom,
  changedOn: string,
): RowWrite {
  return {
    table: 'course_schedule',
    id: scheduleId(courseId, appliesFrom),
    fields: { courseId, appliesFrom, weekdays },
    always: { changedOn },
  };
}

/** Deletes the schedule version still to come from this day; the server refuses one that applied. */
function scheduleDelete(courseId: string, appliesFrom: string, changedOn: string): RowDelete {
  return {
    table: 'course_schedule',
    id: scheduleId(courseId, appliesFrom),
    delete: true,
    fields: { changedOn },
  };
}
