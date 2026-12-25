import { afterEach, describe, expect, it, vi } from 'vitest';
import { addDays, addYears, weekdayOf } from '.';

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

describe('addYears', () => {
  it.each([
    ['2026-12-25', -1, '2025-12-25'],
    ['2026-12-25', 1, '2027-12-25'],
    // A year without 29 February has the 28th instead, as on the server.
    ['2028-02-29', -1, '2027-02-28'],
    ['2028-02-29', 4, '2032-02-29'],
  ])('%s and %i years is %s', (day, years, expected) => {
    expect(addYears(day, years)).toBe(expected);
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

describe('Days counted one by one where the clock changes', () => {
  afterEach(() => {
    vi.unstubAllEnvs();
  });

  // Madrid's clock changes at night; Santiago's in spring at midnight, which that day doesn't have.
  it.each([
    ['Europe/Madrid', '2026-03-28', ['2026-03-29', '2026-03-30'], [7, 1]],
    ['Europe/Madrid', '2026-10-24', ['2026-10-25', '2026-10-26'], [7, 1]],
    ['America/Santiago', '2026-09-05', ['2026-09-06', '2026-09-07'], [7, 1]],
  ])('%s, from %s: none is skipped or repeated', (zone, from, days, weekdays) => {
    vi.stubEnv('TZ', zone);
    // The zone is in effect: its clock does change that year.
    expect(new Date(2026, 0, 1).getTimezoneOffset()).not.toBe(
      new Date(2026, 6, 1).getTimezoneOffset(),
    );

    const next = addDays(from, 1);
    expect([next, addDays(next, 1)]).toEqual(days);
    expect(days.map(weekdayOf)).toEqual(weekdays);
    expect(addDays(next, -1)).toBe(from);
  });
});
