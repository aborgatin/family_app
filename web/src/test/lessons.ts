import { nameBasedId } from '@/shared/sync';
import { fixtureId, masha } from './fixtures';

/*
 * The «Занятия» fakes (spec #330): `course` and `course_schedule` rows as the pull sends them.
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
