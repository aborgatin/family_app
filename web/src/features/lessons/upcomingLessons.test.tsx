import { screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { describe, expect, it } from 'vitest';
import { expectRows, NEXT, seedCourse, setUpLessonsTests } from '@/test/lessons';
import { renderApp } from '@/test/renderApp';
import type { CourseRecords } from './courseLessons';
import { upcomingLessons } from './courseLessons';

// «Ближайшие уроки» of a Course: which are paid for, and «Показать ещё».

setUpLessonsTests();

/** Fridays from 25 December 2026, with this many Lessons paid. */
function fridays(alreadyPaid: number, fields: Partial<CourseRecords> = {}): CourseRecords {
  return {
    firstDay: '2026-12-25',
    finishedDay: null,
    resumedDay: null,
    alreadyPaid,
    dueAt: 'FIRST_UNPAID',
    schedules: [{ appliesFrom: '2026-12-25', weekdays: [5] }],
    breaks: [],
    payments: [],
    changes: [],
    ...fields,
  };
}

const paid = (course: CourseRecords, count = 3) =>
  upcomingLessons(course, '2026-12-25', count).lessons.map(({ lesson, paid }) => [
    lesson.day,
    paid,
  ]);

describe('upcomingLessons', () => {
  it('pays for the nearest Lessons, today’s first', () => {
    expect(paid(fridays(2))).toEqual([
      ['2026-12-25', true],
      ['2027-01-01', true],
      ['2027-01-08', false],
    ]);
  });

  it.each([0, -2])('pays for none with %s left', (left) => {
    expect(paid(fridays(left)).map(([, isPaid]) => isPaid)).toEqual([false, false, false]);
  });

  it('passes a cancelled Lesson by, unless it still counts', () => {
    const cancelled = {
      id: 'c',
      scheduledDay: '2026-12-25',
      day: '2026-12-25',
      cancelled: true,
      stillCounts: false,
    };
    expect(paid(fridays(1, { changes: [cancelled] }))).toEqual([
      ['2026-12-25', false],
      ['2027-01-01', true],
      ['2027-01-08', false],
    ]);
    expect(paid(fridays(1, { changes: [{ ...cancelled, stillCounts: true }] }))).toEqual([
      ['2026-12-25', false],
      ['2027-01-01', false],
      ['2027-01-08', false],
    ]);
  });

  it('counts the Lessons not shown before a later changed one', () => {
    const added = {
      id: 'a',
      scheduledDay: null,
      day: '2027-02-01',
      cancelled: false,
      stillCounts: false,
    };
    // Six Fridays come before 1 February.
    expect(paid(fridays(6, { changes: [added] })).at(-1)).toEqual(['2027-02-01', false]);
    expect(paid(fridays(7, { changes: [added] })).at(-1)).toEqual(['2027-02-01', true]);
  });

  it('has no more once the schedule ends', () => {
    const course = fridays(1, { finishedDay: '2027-01-08' });
    expect(upcomingLessons(course, '2026-12-25', 3).more).toBe(false);
    expect(upcomingLessons(course, '2026-12-25', 2).more).toBe(true);
  });
});

describe('«Ближайшие уроки»', () => {
  it('says «оплачен» on the paid Lessons, and «Показать ещё» adds five', async () => {
    const user = userEvent.setup();
    const course = seedCourse('Плавание', { alreadyPaid: 7, weekdays: [5] });
    renderApp(`/lessons/${course.id}`);

    await user.click(await screen.findByRole('button', { name: 'Показать ещё' }));

    await expectRows(NEXT, [
      'Пт, 25 декабря',
      'Пт, 1 января',
      'Пт, 8 января',
      'Пт, 15 января',
      'Пт, 22 января',
      'Пт, 29 января',
      'Пт, 5 февраля',
      'Пт, 12 февраля',
      'Добавить урок',
    ]);
    await waitFor(() => {
      const region = screen.getByRole('region', { name: NEXT });
      expect(within(region).getAllByText('оплачен')).toHaveLength(4);
      expect(within(region).getByRole('button', { name: 'Показать ещё' })).toBeInTheDocument();
    });
  });
});
