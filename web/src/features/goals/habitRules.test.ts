import { describe, expect, it } from 'vitest';
import { checkInId, checkInsThisPeriod, streak, weekOf, type StreakHabit } from './habitRules';

// The Habit rules (spec #151 "Client-side rules", ticket #160): the Streak, the Check-ins of the
// current period, the week grid's days and the Check-in id. 2026-12-10 is a Thursday; 2026-12-07
// a Monday.

const TODAY = '2026-12-10';

function habit(more: Partial<StreakHabit> = {}): StreakHabit {
  return {
    period: 'DAY',
    timesPerPeriod: 1,
    createdOn: '2026-11-01',
    stoppedPeriods: [],
    ...more,
  };
}

/** Every day from `from` to `to`, both included. */
function days(from: string, to: string): string[] {
  const all: string[] = [];
  for (let day = new Date(`${from}T12:00:00`); ; day.setDate(day.getDate() + 1)) {
    const written = `${String(day.getFullYear())}-${String(day.getMonth() + 1).padStart(2, '0')}-${String(day.getDate()).padStart(2, '0')}`;
    all.push(written);
    if (written === to) return all;
  }
}

describe('streak', () => {
  it('is 0 without Check-ins', () => {
    expect(streak(habit(), [], TODAY)).toBe(0);
  });

  it('counts the days in a row up to yesterday while today is not checked in yet', () => {
    expect(streak(habit(), ['2026-12-07', '2026-12-08', '2026-12-09'], TODAY)).toBe(3);
  });

  it('counts today once it is checked in', () => {
    expect(streak(habit(), ['2026-12-08', '2026-12-09', TODAY], TODAY)).toBe(3);
  });

  it('ends at the first period that falls short', () => {
    expect(streak(habit(), ['2026-12-05', '2026-12-07', '2026-12-08', '2026-12-09'], TODAY)).toBe(
      3,
    );
    expect(streak(habit(), ['2026-12-07', '2026-12-08'], TODAY)).toBe(0);
  });

  it('counts a week done its N times, weeks from Monday', () => {
    const weekly = habit({ period: 'WEEK', timesPerPeriod: 2 });
    // Nov 30 – Dec 6 (Sat and Sun), Nov 23 – 29 (Mon and Sun), Nov 16 – 22 (once).
    const checkIns = ['2026-11-17', '2026-11-23', '2026-11-29', '2026-12-05', '2026-12-06'];

    expect(streak(weekly, checkIns, TODAY)).toBe(2);
    // Weeks from Sunday would give 1: Nov 22 – 28 holds Nov 23 alone.
    expect(streak(weekly, [...checkIns, '2026-12-07'], TODAY)).toBe(2);
    expect(streak(weekly, [...checkIns, '2026-12-07', '2026-12-08'], TODAY)).toBe(3);
  });

  it('counts months across a year boundary', () => {
    const monthly = habit({ period: 'MONTH', timesPerPeriod: 2 });
    const checkIns = ['2026-11-03', '2026-11-20', '2026-12-01', '2026-12-31', '2027-01-02'];

    expect(streak(monthly, checkIns, '2027-01-15')).toBe(2);
    expect(streak(monthly, [...checkIns, '2027-01-14'], '2027-01-15')).toBe(3);
  });

  it('counts stopped periods neither way', () => {
    const checkIns = ['2026-12-01', '2026-12-02', '2026-12-07', '2026-12-08', '2026-12-09'];

    expect(
      streak(
        habit({ stoppedPeriods: [{ from: '2026-12-03', to: '2026-12-06' }] }),
        checkIns,
        TODAY,
      ),
    ).toBe(5);
    expect(streak(habit(), checkIns, TODAY)).toBe(3);
  });

  it('skips a period the Habit was stopped in for part of it, and one it is still stopped in', () => {
    const weekly = habit({ period: 'WEEK', timesPerPeriod: 3 });
    // Nov 23 – 29 done; Nov 30 – Dec 6 stopped from Thursday, done twice; this week still stopped.
    const checkIns = ['2026-11-23', '2026-11-24', '2026-11-25', '2026-11-30', '2026-12-01'];
    const stoppedPeriods = [
      { from: '2026-12-03', to: '2026-12-04' },
      { from: '2026-12-09', to: null },
    ];

    expect(streak({ ...weekly, stoppedPeriods }, checkIns, TODAY)).toBe(1);
  });

  it('counts the first period only if it was done', () => {
    const weekly = habit({ period: 'WEEK', timesPerPeriod: 3, createdOn: '2026-11-25' });
    const lastWeek = ['2026-11-30', '2026-12-02', '2026-12-04'];

    // Created on a Wednesday and done twice that week: the first week falls short.
    expect(streak(weekly, ['2026-11-26', '2026-11-27', ...lastWeek], TODAY)).toBe(1);
    expect(streak(weekly, ['2026-11-26', '2026-11-27', '2026-11-29', ...lastWeek], TODAY)).toBe(2);
  });

  it('starts with the period of the earliest Check-in when it is before the creation', () => {
    const daily = habit({ createdOn: '2026-12-05' });

    expect(streak(daily, days('2026-11-28', '2026-12-09'), TODAY)).toBe(12);
  });
});

describe('checkInsThisPeriod', () => {
  it('counts the Check-ins of today, this week from Monday or this month', () => {
    const checkIns = ['2026-11-30', '2026-12-06', '2026-12-07', TODAY];

    expect(checkInsThisPeriod(habit(), checkIns, TODAY)).toBe(1);
    expect(checkInsThisPeriod(habit({ period: 'WEEK' }), checkIns, TODAY)).toBe(2);
    expect(checkInsThisPeriod(habit({ period: 'MONTH' }), checkIns, TODAY)).toBe(3);
  });
});

describe('weekOf', () => {
  it('is the days of the week, Monday to Sunday', () => {
    expect(weekOf(TODAY)).toEqual(days('2026-12-07', '2026-12-13'));
    expect(weekOf('2026-12-13')).toEqual(days('2026-12-07', '2026-12-13'));
    expect(weekOf('2026-12-31')).toEqual(days('2026-12-28', '2027-01-03'));
  });
});

// UUID v5 (RFC 9562): the ids Python's `uuid.uuid5(habitId, day)` gives.
describe('checkInId', () => {
  const jogging = '4ab10000-0000-4000-8000-000000000001';

  it('is the UUID v5 of the day in the Habit’s id, the same every time', () => {
    expect(checkInId(jogging, '2026-12-10')).toBe('06f54217-69c3-5438-8178-25deb900269c');
    expect(checkInId(jogging, '2026-12-10')).toBe(checkInId(jogging, '2026-12-10'));
  });

  it('differs from day to day', () => {
    expect(checkInId(jogging, '2026-12-09')).toBe('b3e93491-bcce-557d-8bd1-d3c49f4d602e');
  });
});
