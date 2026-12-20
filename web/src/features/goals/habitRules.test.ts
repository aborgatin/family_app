import { describe, expect, it } from 'vitest';
import streakCases from './cases/streak.json';
import {
  checkInsThisPeriod,
  HABIT_PERIODS,
  streak,
  weekOf,
  type HabitPeriod,
  type StreakHabit,
} from './habitRules';

// The Habit rules (spec #151 "Client-side rules", ticket #160): the Streak, the Check-ins of the
// current period, the week grid's days and the Check-in id. 2026-12-10 is a Thursday; 2026-12-07
// a Monday.

const TODAY = '2026-12-10';

/** A period as the case files write it, checked: JSON types it as any string. */
function asPeriod(period: string): HabitPeriod {
  const found = HABIT_PERIODS.find((known) => known === period);
  if (found === undefined) throw new Error(`unknown period ${period}`);
  return found;
}

/** A case file's Habit as the Streak reads it. */
function asHabit(habit: Omit<StreakHabit, 'period'> & { period: string }): StreakHabit {
  return { ...habit, period: asPeriod(habit.period) };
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

// The Streak and this period's count run the cases the server's Java port runs too (spec #167
// "Java ports"): cases/streak.json.

describe('streak', () => {
  it.each(streakCases.streak)('$name', ({ habit, checkIns, today, streak: expected }) => {
    expect(streak(asHabit(habit), checkIns, today)).toBe(expected);
  });
});

describe('checkInsThisPeriod', () => {
  it.each(streakCases.thisPeriod)('$name', ({ period, checkIns, today, count }) => {
    expect(checkInsThisPeriod({ period: asPeriod(period) }, checkIns, today)).toBe(count);
  });
});

describe('weekOf', () => {
  it('is the days of the week, Monday to Sunday', () => {
    expect(weekOf(TODAY)).toEqual(days('2026-12-07', '2026-12-13'));
    expect(weekOf('2026-12-13')).toEqual(days('2026-12-07', '2026-12-13'));
    expect(weekOf('2026-12-31')).toEqual(days('2026-12-28', '2027-01-03'));
  });
});
