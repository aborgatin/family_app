import { describe, expect, it } from 'vitest';
import type { Weekday } from '@/shared/ui';
import file from './cases/courseLessons.json';
import { courseLessons } from './courseLessons';

// The counting rule (spec #330, tickets #333, #335 and #337, ADR-0017) over the example cases the
// server runs too. What a case leaves out is said in the file's `_about`.

describe('The Lessons of a Course', () => {
  it.each(file.cases)('$name', ({ course, today, expected }) => {
    const lessons = courseLessons(
      {
        finishedDay: null,
        payments: [],
        breaks: [],
        changes: [],
        ...course,
        // JSON types a weekday as any number.
        schedules: course.schedules.map((version) => ({
          ...version,
          weekdays: version.weekdays as Weekday[],
        })),
      },
      today,
    );
    const asked = Object.keys(expected) as (keyof typeof expected)[];
    expect(Object.fromEntries(asked.map((answer) => [answer, lessons[answer]]))).toEqual(expected);
  });
});
