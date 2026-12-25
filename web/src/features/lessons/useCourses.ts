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
import type { Weekday } from '@/shared/ui';
import {
  lessonChangeId,
  scheduleId,
  type Course,
  type CourseDetails,
  type CoursePayment,
  type CourseSchedule,
  type LessonChange,
  type PaymentDetails,
} from './courseRows';
import {
  courseLessons,
  isChanged,
  scheduleOn,
  type CourseLessons,
  type Lesson,
} from './courseLessons';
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
  /** The weekdays of the schedule in force today. */
  weekdays: readonly Weekday[];
  /** All the versions of its schedule, in no order. */
  schedules: readonly CourseSchedule[];
  /** Its count of paid Lessons left, its next and past Lessons, as they stand today. */
  lessons: CourseLessons;
  /** Its Payments, in no particular order. */
  payments: readonly CoursePayment[];
}

/** What a Member says of a Lesson in its sheet. */
export type LessonOutcome =
  /** It takes place, or did: a scheduled one on its scheduled day, an added one on its own. */
  | { kind: 'held' }
  | { kind: 'moved'; day: string }
  /** It doesn't take place on the day it is on; `stillCounts`: it uses up a paid one all the same. */
  | { kind: 'cancelled'; stillCounts: boolean };

/** The Courses of one person; `child` is `undefined` for the Member's own. */
export interface CourseGroup {
  child: { id: string; name: string } | undefined;
  /** By name; never empty. */
  courses: ShownCourse[];
}

/** Names compare the Russian way («ё» sorts with «е»). */
const byName = new Intl.Collator('ru');

/** A new Course's id, made on the device (S3) once when its sheet opens. */
export function newCourseId(): string {
  return crypto.randomUUID();
}

/** A new Payment's id, made on the device (S3) once when its sheet opens. */
export function newPaymentId(): string {
  return crypto.randomUUID();
}

/** An added Lesson's id, made on the device (S3) once when its sheet opens. */
export function newLessonId(): string {
  return crypto.randomUUID();
}

/**
 * The Courses the Member sees (the pull never brings the other Member's own): the only data access
 * of this feature. It reads the local store and writes through the Outbox (S4), so it works the
 * same offline. A Course whose Child is gone is left out: the server deletes it with the Child.
 *
 * - `load`: the Courses by person, the Children in Home's order, those without a Course left out,
 *   then the Member's own. `loading` until the first local read, and while there are none and no
 *   pull has brought them yet (a new device, an app just updated);
 * - `create(id, course)`: adds a Course from today with the first version of its schedule;
 * - `save(id, changes)`: changes a Course and the versions of its schedule (`scheduleChange`), in
 *   one step;
 * - `remove(id)`: deletes it; the server deletes all that belongs to it, and the pull that follows
 *   takes that off the device (`DEPENDENT_TABLES`);
 * - `recordPayment(id, courseId, details)`: adds a Payment, recorded by the Member here until the
 *   server says so; `correctPayment(id, details)` sends what differs, `deletePayment(id)` deletes;
 * - `changeLesson(courseId, lesson, outcome)`: cancels or moves a Lesson, or undoes that;
 *   `addLesson(id, courseId, day)` adds one outside the schedule, `deleteLesson(id)` deletes it.
 */
export function useCourses() {
  const memberId = useSession().session.member?.id;
  const children = useChildren().load;
  const courses = useRows('course') as Course[] | undefined;
  const schedules = useRows('course_schedule') as CourseSchedule[] | undefined;
  const payments = useRows('course_payment') as CoursePayment[] | undefined;
  const changes = useRows('lesson_change') as LessonChange[] | undefined;
  const pulled = useTablePulled('course');
  const today = dayOf(useNow());

  const load = useMemo<LocalLoad<CourseGroup>>(() => {
    if (
      courses === undefined ||
      schedules === undefined ||
      payments === undefined ||
      changes === undefined ||
      children.status === 'loading'
    ) {
      return { status: 'loading' };
    }
    const shown = (belongs: (course: Course) => boolean): ShownCourse[] =>
      courses
        .filter(belongs)
        .map((course) => {
          const versions = schedules.filter(({ courseId }) => courseId === course.id);
          const paid = payments.filter(({ courseId }) => courseId === course.id);
          return {
            ...course,
            schedules: versions,
            weekdays: scheduleOn(versions, today)?.weekdays ?? [],
            lessons: courseLessons(
              {
                ...course,
                schedules: versions,
                payments: paid,
                changes: changes.filter(({ courseId }) => courseId === course.id),
              },
              today,
            ),
            payments: paid,
          };
        })
        .sort((a, b) => byName.compare(a.name, b.name) || byId(a, b));
    const groups = [
      ...children.value.map((child) => ({
        child,
        courses: shown(({ childId }) => childId === child.id),
      })),
      { child: undefined, courses: shown((course) => course.memberId === memberId) },
    ].filter((group) => group.courses.length > 0);
    return groups.length === 0 && pulled !== true
      ? { status: 'loading' }
      : { status: 'ready', value: groups };
  }, [courses, schedules, payments, changes, children, pulled, today, memberId]);

  const create = useCallback((id: string, { person, weekdays, ...details }: NewCourse) => {
    const firstDay = dayOf(new Date());
    return upsertRows([
      {
        table: 'course',
        id,
        fields: { childId: null, memberId: null, ...person, ...details, firstDay },
      },
      scheduleWrite(id, { appliesFrom: firstDay, weekdays }),
    ]);
  }, []);

  const save = useCallback(
    (id: string, { details, schedule }: CourseChanges) =>
      writeRows([
        { table: 'course', id, fields: { ...details } },
        ...(schedule?.remove ?? []).map((day) => scheduleDelete(id, day)),
        ...(schedule?.write === undefined ? [] : [scheduleWrite(id, schedule.write)]),
      ]),
    [],
  );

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
    async (courseId: string, lesson: Lesson, outcome: LessonOutcome) => {
      const scheduledDay = lesson.addedId === undefined ? (lesson.movedFrom ?? lesson.day) : null;
      const id = lesson.addedId ?? lessonChangeId(courseId, lesson.movedFrom ?? lesson.day);
      const asScheduled =
        outcome.kind === 'held' || (outcome.kind === 'moved' && outcome.day === scheduledDay);
      if (asScheduled && scheduledDay !== null) {
        // Only what differs from the schedule is stored (ADR-0017).
        if (isChanged(lesson)) await deleteRow('lesson_change', id);
        return;
      }
      await upsertRow('lesson_change', id, {
        courseId,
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
      upsertRow('lesson_change', id, {
        courseId,
        scheduledDay: null,
        day,
        cancelled: false,
        stillCounts: false,
      }),
    [],
  );
  const deleteLesson = useCallback((id: string) => deleteRow('lesson_change', id), []);

  return {
    load,
    create,
    save,
    remove,
    recordPayment,
    correctPayment,
    deletePayment,
    changeLesson,
    addLesson,
    deleteLesson,
  };
}

/**
 * The write of a Course's schedule version. The server takes no day before the one the change was
 * made on, and learns that one from `changedOn`: a push made offline may reach it days later.
 */
function scheduleWrite(courseId: string, { appliesFrom, weekdays }: ScheduleFrom): RowWrite {
  return {
    table: 'course_schedule',
    id: scheduleId(courseId, appliesFrom),
    fields: { courseId, appliesFrom, weekdays },
    always: { changedOn: dayOf(new Date()) },
  };
}

/** Deletes the schedule version still to come from this day; the server refuses one that applied. */
function scheduleDelete(courseId: string, appliesFrom: string): RowDelete {
  return {
    table: 'course_schedule',
    id: scheduleId(courseId, appliesFrom),
    delete: true,
    fields: { changedOn: dayOf(new Date()) },
  };
}
