import { describe, expect, it } from 'vitest';
import type { Weekday } from '@/shared/ui';
import type { DueAt } from './courseRows';
import file from './cases/courseLessons.json';
import { courseLessons, isDue, type CourseRecords } from './courseLessons';

// The counting rule and «Due a Payment» (spec #330, tickets #333, #335, #337 and #338, ADR-0017)
// over the example cases the server runs too. What a case leaves out is said in the file's `_about`.

describe('The Lessons of a Course', () => {
  it.each(file.cases)('$name', ({ course, today, expected }) => {
    const records: CourseRecords = {
      finishedDay: null,
      resumedDay: null,
      payments: [],
      breaks: [],
      changes: [],
      ...course,
      // JSON types these as any string and any number.
      dueAt: (course.dueAt ?? 'FIRST_UNPAID') as DueAt,
      schedules: course.schedules.map((version) => ({
        ...version,
        weekdays: version.weekdays as Weekday[],
      })),
    };
    const lessons = courseLessons(records, today);
    const answers = { ...lessons, due: isDue(records, lessons, today) };
    const asked = Object.keys(expected) as (keyof typeof expected)[];
    expect(Object.fromEntries(asked.map((answer) => [answer, answers[answer]]))).toEqual(expected);
  });
});
