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
  scheduleId,
  type Course,
  type CourseDetails,
  type CoursePayment,
  type CourseSchedule,
  type PaymentDetails,
} from './courseRows';
import { courseLessons, scheduleOn, type CourseLessons } from './courseLessons';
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
 *   takes that off the device (`DEPENDENT_TABLES`).
 * - `recordPayment(id, courseId, details)`: adds a Payment, recorded by the Member here until the
 *   server says so; `correctPayment(id, details)` sends what differs, `deletePayment(id)` deletes.
 */
export function useCourses() {
  const memberId = useSession().session.member?.id;
  const children = useChildren().load;
  const courses = useRows('course') as Course[] | undefined;
  const schedules = useRows('course_schedule') as CourseSchedule[] | undefined;
  const payments = useRows('course_payment') as CoursePayment[] | undefined;
  const pulled = useTablePulled('course');
  const today = dayOf(useNow());

  const load = useMemo<LocalLoad<CourseGroup>>(() => {
    if (
      courses === undefined ||
      schedules === undefined ||
      payments === undefined ||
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
            lessons: courseLessons({ ...course, schedules: versions, payments: paid }, today),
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
  }, [courses, schedules, payments, children, pulled, today, memberId]);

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

  return { load, create, save, remove, recordPayment, correctPayment, deletePayment };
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
