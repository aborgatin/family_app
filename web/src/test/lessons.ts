import { screen, within } from '@testing-library/react';
import type { UserEvent } from '@testing-library/user-event';
import { nameBasedId } from '@/shared/sync';
import { anna, fixtureId, masha } from './fixtures';

/*
 * The «Занятия» helpers (spec #330): `course`, `course_schedule`, `course_payment` and
 * `lesson_change` rows as the pull sends them, and the steps in «Новое занятие».
 */

let courses = 0;

/** A Course as the pull sends it: Маша's, from 1 December 2026, unless `fields` say otherwise. */
export function courseRow(name: string, fields: Record<string, unknown> = {}) {
  courses += 1;
  return {
    id: fixtureId('c0075e00', courses),
    memberId: null as string | null,
    childId: masha.id as string | null,
    name,
    icon: 'study',
    iconColor: 'blue',
    packageLessons: 8,
    packageSum: null as number | null,
    packageCurrency: 'EUR',
    alreadyPaid: 0,
    firstDay: '2026-12-01',
    dueAt: 'FIRST_UNPAID',
    finishedDay: null as string | null,
    ...fields,
  };
}

/** The version of the Course's schedule from `appliesFrom`, under the id every device gives it. */
export function scheduleRow(
  courseId: string,
  weekdays: readonly number[],
  appliesFrom = '2026-12-01',
) {
  return { id: nameBasedId(courseId, appliesFrom), courseId, appliesFrom, weekdays };
}

let payments = 0;

/** A Payment of the Course as the pull sends it: Anna's, without a sum, unless `fields` say so. */
export function paymentRow(
  courseId: string,
  lessons: number,
  paidDay: string,
  fields: Record<string, unknown> = {},
) {
  payments += 1;
  return {
    id: fixtureId('9a7e0000', payments),
    courseId,
    lessons,
    sum: null as number | null,
    currency: 'EUR',
    paidDay,
    recordedById: anna.id,
    via: null as string | null,
    ...fields,
  };
}

/**
 * The change to the Course's Lesson of `scheduledDay` as the pull sends it, under the id every
 * device gives it: cancelled there, unless `fields` say otherwise (`day`: moved).
 */
export function changeRow(
  courseId: string,
  scheduledDay: string,
  fields: Record<string, unknown> = { cancelled: true },
) {
  return {
    id: nameBasedId(courseId, scheduledDay),
    courseId,
    scheduledDay: scheduledDay as string | null,
    day: scheduledDay,
    cancelled: false,
    stillCounts: false,
    ...fields,
  };
}

let addedLessons = 0;

/** A Lesson added to the Course outside its schedule, as the pull sends it. */
export function addedLessonRow(
  courseId: string,
  day: string,
  fields: Record<string, unknown> = {},
) {
  addedLessons += 1;
  return {
    ...changeRow(courseId, day, fields),
    id: fixtureId('adde0000', addedLessons),
    scheduledDay: null,
  };
}

/** Opens «Новое занятие» with the «+» of the nav bar. */
export async function openNewCourse(user: UserEvent) {
  await user.click(
    within(await screen.findByRole('banner')).getByRole('button', { name: 'Новое занятие' }),
  );
  return within(await screen.findByRole('dialog', { name: 'Новое занятие' }));
}
export type CourseSheet = Awaited<ReturnType<typeof openNewCourse>>;

/** Chooses who is taught, once the Children are read from the local store. */
export async function choosePerson(user: UserEvent, sheet: CourseSheet, who: string) {
  const person = sheet.getByRole('combobox', { name: 'Кто занимается' });
  await user.selectOptions(person, await within(person).findByRole('option', { name: who }));
}
