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
  type LocalLoad,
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

/** Whose a new Course is: a Child or the Member themselves. */
export type CoursePerson = { childId: string } | { memberId: string };

/** A new Course as «Новое занятие» saves it. */
export interface NewCourse extends CourseDetails {
  person: CoursePerson;
  weekdays: readonly Weekday[];
}

/** A Course with what its screens show besides its own fields. */
export interface ShownCourse extends Course {
  /** The weekdays of the schedule in force today. */
  weekdays: readonly Weekday[];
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
      {
        table: 'course_schedule',
        id: scheduleId(id, firstDay),
        fields: { courseId: id, appliesFrom: firstDay, weekdays },
      },
    ]);
  }, []);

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

  return { load, create, recordPayment, correctPayment, deletePayment };
}
