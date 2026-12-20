import { describe, expect, it } from 'vitest';
import { localDay } from '@/shared/dates';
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
import progressCases from './cases/progress.json';
import yearMarkerCases from './cases/yearMarker.json';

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

// The Year marker and Progress run the cases the server's Java ports run too (spec #167 "Java
// ports"): cases/*.json.

describe('yearMarker', () => {
  it.each(yearMarkerCases.yearMarker)('$name', ({ year, today, percent }) => {
    expect(yearMarker(year, localDay(today))).toBeCloseTo(percent, 9);
  });
});

describe('numberProgress', () => {
  it.each(progressCases.number)('$name', ({ start, target, current, percent }) => {
    expect(numberProgress({ start, target, current })).toBeCloseTo(percent, 9);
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
  it.each(progressCases.steps)('$name', ({ done, all, percent }) => {
    expect(stepsProgress({ done, all })).toBeCloseTo(percent, 9);
  });
});

describe('From habit progress', () => {
  it.each(progressCases.checkInsIn)('$name', ({ year, days, counted }) => {
    expect(checkInsIn(year, days)).toBe(counted);
  });

  it.each(progressCases.habit)('$name', ({ counted, target, percent }) => {
    expect(habitProgress({ counted, target })).toBeCloseTo(percent, 9);
  });
});
