import { screen, waitFor, within } from '@testing-library/react';
import type { UserEvent } from '@testing-library/user-event';
import { afterEach, beforeEach, expect, vi } from 'vitest';
import { nameBasedId } from '@/shared/sync';
import { anna, boris, fixtureId, masha, membersHandler, petya, sessionHandler } from './fixtures';
import { server } from './server';
import { syncServer } from './syncServer';

/*
 * The «Занятия» helpers (spec #330): `course`, `course_schedule`, `course_payment`, `lesson_change`
 * and `course_break` rows as the pull sends them, the steps in «Новое занятие», and what a Course's
 * screen shows.
 */

/** «Now» in the Lessons tests: Friday 25 December 2026, noon. */
const FRIDAY = new Date(2026, 11, 25, 12, 0);

/**
 * Before each test of the file: it is `FRIDAY`, Anna is logged in, Boris is the other Member, and
 * the Children are Петя and Маша. Only `Date` is faked: a test moves it with `vi.setSystemTime`.
 */
export function setUpLessonsTests(): void {
  beforeEach(() => {
    vi.useFakeTimers({ toFake: ['Date'], now: FRIDAY });
    document.cookie = 'XSRF-TOKEN=token-from-server';
    server.use(sessionHandler({ bootstrapRequired: false, member: anna }).handler);
    server.use(membersHandler([anna, boris]));
    syncServer.seed('member', [
      { id: anna.id, displayName: 'Анна', grammaticalGender: 'FEMININE' },
      { id: boris.id, displayName: 'Борис', grammaticalGender: 'MASCULINE' },
    ]);
    syncServer.seed('child', [petya, masha]);
  });
  afterEach(() => {
    vi.useRealTimers();
    document.cookie = 'XSRF-TOKEN=; expires=Thu, 01 Jan 1970 00:00:00 GMT';
  });
}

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
    resumedDay: null as string | null,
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

/** Seeds a Course (`courseRow`) with these weekdays, none by default, from its first day. */
export function seedCourse(
  name: string,
  { weekdays = [], ...fields }: { weekdays?: number[] } & Record<string, unknown> = {},
) {
  const course = courseRow(name, fields);
  syncServer.seed('course', [course]);
  syncServer.seed('course_schedule', [scheduleRow(course.id, weekdays, course.firstDay)]);
  return course;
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

let breaks = 0;

/** A Break of the Course as the pull sends it; without `lastDay` its end isn't known. */
export function breakRow(courseId: string, firstDay: string, lastDay: string | null = null) {
  breaks += 1;
  return { id: fixtureId('b4ea0000', breaks), courseId, firstDay, lastDay };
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

/** Waits until the screen with this title waits for the held pull (the app's own start is over). */
export async function loadingUnder(title: string) {
  await screen.findByRole('heading', { level: 1, name: title });
  await waitFor(() => {
    expect(syncServer.pulls).toHaveLength(1);
  });
  expect(await screen.findByText('Загрузка…')).toBeInTheDocument();
}

/** The row «Осталось уроков» of a Course's screen, with its value. */
export async function leftRow(): Promise<HTMLElement> {
  const label = await screen.findByText('Осталось уроков');
  const row = label.parentElement?.parentElement;
  if (!row) throw new Error('«Осталось уроков» is in no row');
  return row;
}

/** Waits until «Осталось уроков» on a Course's screen reads `count`: «6», «долг 1». */
export async function expectLeft(count: string) {
  const row = await leftRow();
  await waitFor(() => {
    expect(row.textContent).toBe(`Осталось уроков${count}`);
  });
}

/** The sections of a Course's screen, by header. */
export const NEXT = 'Ближайшие уроки';
export const HISTORY = 'История';

/**
 * Waits until the section `header` has these rows, top to bottom, each as «title | second line, if
 * any | value, if any»; `[]` also when it isn't on the screen.
 */
export async function expectRows(header: string, rows: string[]) {
  await waitFor(() => {
    const [, cell] = screen.queryByRole('region', { name: header })?.children ?? [];
    const shown = Array.from(cell?.children ?? [], rowText);
    // «Показать ещё» is left out for the same reason as «оплачен» (`rowText`).
    expect(shown.filter((row) => row !== 'Показать ещё')).toEqual(rows);
  });
}

function rowText(row: Element): string {
  const parts = Array.from(
    row.querySelectorAll(':scope > span > span, :scope > span:not(:has(span))'),
    (part) => part.textContent,
  );
  // A text outside those parts would go unnoticed.
  expect(parts.join('')).toBe(row.textContent);
  // «оплачен» is left out: the tests here are about which Lessons there are; which of them are paid
  // for is `upcomingLessons.test.tsx`'s.
  return parts
    .filter((part) => part !== 'оплачен')
    .join(' | ')
    .replaceAll('\u00a0', ' ');
}
