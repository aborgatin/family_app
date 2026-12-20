import { describe, expect, it } from 'vitest';
import {
  canCarryOver,
  checkInsIn,
  habitProgress,
  hubYear,
  hubYears,
  newGoalYear,
  newGoalYears,
  numberProgress,
  parseDecimal,
  stepsProgress,
  yearMarker,
} from './goalRules';

// The Goals' pure rules (spec #151 "Client-side rules", ticket #157): the hub's year by default,
// the year marker, Number progress, and reading a decimal as the Member types it.

describe('hubYear', () => {
  it('is this year before December', () => {
    expect(hubYear(new Date(2026, 10, 30, 23, 59), new Set([2026, 2027]))).toBe(2026);
  });

  it('is next year in December when it has Goals', () => {
    expect(hubYear(new Date(2026, 11, 1, 0, 1), new Set([2027]))).toBe(2027);
    expect(hubYear(new Date(2026, 11, 31), new Set([2026, 2027]))).toBe(2027);
  });

  it('is this year in December while next year has no Goals', () => {
    expect(hubYear(new Date(2026, 11, 20), new Set([2026, 2025]))).toBe(2026);
    expect(hubYear(new Date(2026, 11, 20), new Set())).toBe(2026);
  });
});

describe('newGoalYears', () => {
  it('is this year alone until October 31st', () => {
    expect(newGoalYears(new Date(2026, 0, 1))).toEqual([2026]);
    expect(newGoalYears(new Date(2026, 9, 31, 23, 59))).toEqual([2026]);
  });

  it('is this year and next from November 1st', () => {
    expect(newGoalYears(new Date(2026, 10, 1, 0, 1))).toEqual([2026, 2027]);
    expect(newGoalYears(new Date(2026, 11, 31))).toEqual([2026, 2027]);
  });
});

describe('hubYears', () => {
  it('are the years with Goals plus this year, oldest first, before November', () => {
    expect(hubYears(new Date(2026, 5, 10), new Set([2024, 2026]))).toEqual([2024, 2026]);
    expect(hubYears(new Date(2026, 5, 10), new Set())).toEqual([2026]);
    expect(hubYears(new Date(2026, 5, 10), new Set([2027]))).toEqual([2026, 2027]);
  });

  it('take in next year from November', () => {
    expect(hubYears(new Date(2026, 10, 1), new Set([2024]))).toEqual([2024, 2026, 2027]);
  });
});

describe('canCarryOver', () => {
  it('takes last year’s Goal to this year, but this year’s to next only from November', () => {
    const june = new Date(2026, 5, 10);
    expect(canCarryOver(2025, june)).toBe(true);
    expect(canCarryOver(2026, june)).toBe(false);
    expect(canCarryOver(2026, new Date(2026, 9, 31, 23, 59))).toBe(false);
    expect(canCarryOver(2026, new Date(2026, 10, 1))).toBe(true);
    expect(canCarryOver(2027, new Date(2026, 10, 1))).toBe(false);
  });

  it('is not allowed into a past year, which the server takes no new Goal for', () => {
    expect(canCarryOver(2024, new Date(2026, 5, 10))).toBe(false);
  });
});

describe('newGoalYear', () => {
  it('is the year shown when it takes new Goals, else the nearest that does', () => {
    const june = new Date(2026, 5, 10);
    expect(newGoalYear(2026, june)).toBe(2026);
    expect(newGoalYear(2027, june)).toBe(2026);
    expect(newGoalYear(2024, june)).toBe(2026);
    const november = new Date(2026, 10, 10);
    expect(newGoalYear(2027, november)).toBe(2027);
    expect(newGoalYear(2028, november)).toBe(2027);
    expect(newGoalYear(2024, november)).toBe(2026);
  });
});

describe('yearMarker', () => {
  it('is the day of the year over the days in it, for the current year', () => {
    expect(yearMarker(2026, new Date(2026, 0, 1, 9))).toBeCloseTo((100 * 1) / 365);
    expect(yearMarker(2026, new Date(2026, 6, 2, 23))).toBeCloseTo((100 * 183) / 365);
    expect(yearMarker(2026, new Date(2026, 11, 31, 23, 59))).toBe(100);
  });

  it('counts the 366 days of a leap year', () => {
    expect(yearMarker(2028, new Date(2028, 11, 30))).toBeCloseTo((100 * 365) / 366);
  });

  it('is 100 % for a past year and 0 % for the next one', () => {
    expect(yearMarker(2025, new Date(2026, 0, 1))).toBe(100);
    expect(yearMarker(2020, new Date(2026, 5, 1))).toBe(100);
    expect(yearMarker(2027, new Date(2026, 11, 31))).toBe(0);
  });
});

describe('numberProgress', () => {
  it('is how far the current value went from the start towards the target', () => {
    expect(numberProgress({ start: 0, target: 80, current: 34 })).toBeCloseTo(42.5);
    expect(numberProgress({ start: 10, target: 20, current: 10 })).toBe(0);
    expect(numberProgress({ start: 10, target: 20, current: 20 })).toBe(100);
  });

  it('counts down when the target is below the start', () => {
    expect(numberProgress({ start: 90, target: 80, current: 85.5 })).toBeCloseTo(45);
    expect(numberProgress({ start: 90, target: 80, current: 80 })).toBe(100);
  });

  it('is clamped to 0–100 %', () => {
    expect(numberProgress({ start: 0, target: 80, current: 100 })).toBe(100);
    expect(numberProgress({ start: 0, target: 80, current: -5 })).toBe(0);
    expect(numberProgress({ start: 90, target: 80, current: 92 })).toBe(0);
    expect(numberProgress({ start: 90, target: 80, current: 75 })).toBe(100);
  });
});

describe('parseDecimal', () => {
  it('reads a decimal comma or point, and spaces between digits', () => {
    expect(parseDecimal('85,5')).toBe(85.5);
    expect(parseDecimal(' 85.5 ')).toBe(85.5);
    expect(parseDecimal('-2')).toBe(-2);
    expect(parseDecimal('1 000')).toBe(1000);
    expect(parseDecimal('0')).toBe(0);
  });

  it('is undefined for anything else', () => {
    expect(parseDecimal('')).toBeUndefined();
    expect(parseDecimal('  ')).toBeUndefined();
    expect(parseDecimal('abc')).toBeUndefined();
    expect(parseDecimal('1,2,3')).toBeUndefined();
    expect(parseDecimal('5 км')).toBeUndefined();
  });
});

describe('stepsProgress (By tasks)', () => {
  it('is the Done steps out of all of them', () => {
    expect(stepsProgress({ done: 3, all: 8 })).toBe(37.5);
    expect(stepsProgress({ done: 8, all: 8 })).toBe(100);
    expect(stepsProgress({ done: 0, all: 2 })).toBe(0);
  });

  it('is 0 with no steps', () => {
    expect(stepsProgress({ done: 0, all: 0 })).toBe(0);
  });
});

describe('From habit progress', () => {
  it('counts the Check-ins dated in the Goal’s year', () => {
    const days = ['2025-12-31', '2026-01-01', '2026-06-15', '2026-12-31', '2027-01-01'];
    expect(checkInsIn(2026, days)).toBe(3);
    expect(checkInsIn(2028, days)).toBe(0);
  });

  it('is those Check-ins out of the target, clamped to 100 %', () => {
    expect(habitProgress({ counted: 34, target: 100 })).toBe(34);
    expect(habitProgress({ counted: 0, target: 100 })).toBe(0);
    expect(habitProgress({ counted: 120, target: 100 })).toBe(100);
  });
});
