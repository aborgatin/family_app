import { describe, expect, it } from 'vitest';
import { addDays, weekdayOf } from '.';

describe('addDays', () => {
  it.each([
    ['2026-12-25', 1, '2026-12-26'],
    ['2026-12-31', 1, '2027-01-01'],
    ['2027-01-01', -1, '2026-12-31'],
    ['2028-02-28', 1, '2028-02-29'],
    ['2026-12-25', 0, '2026-12-25'],
    ['2026-12-25', 365, '2027-12-25'],
  ])('%s and %i days is %s', (day, days, expected) => {
    expect(addDays(day, days)).toBe(expected);
  });
});

describe('weekdayOf', () => {
  it.each([
    ['2026-12-21', 1],
    ['2026-12-25', 5],
    ['2026-12-26', 6],
    ['2026-12-27', 7],
  ])('%s is ISO weekday %i', (day, expected) => {
    expect(weekdayOf(day)).toBe(expected);
  });
});
