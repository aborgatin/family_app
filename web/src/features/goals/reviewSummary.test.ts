import { describe, expect, it } from 'vitest';
import { reviewSummary, type SummaryRows } from './reviewSummary';

// «Как прошёл месяц» (spec #151 "Monthly review summary"), computed on the device: each rated Life
// area's change against the previous month, each Habit's Check-ins in the month, the Goals
// achieved in it, and the Goal list items done in it (in the device's time zone).

const health = { id: 'a1', name: 'Здоровье' };
const work = { id: 'a2', name: 'Работа' };
const money = { id: 'a3', name: 'Деньги' };

const run = { id: 'h1', name: 'Бег', createdOn: '2026-10-01', stoppedPeriods: [] };
const read = { id: 'h2', name: 'Чтение', createdOn: '2026-11-30', stoppedPeriods: [] };

type StoppedPeriod = { from: string; to: string | null };

type Rows = SummaryRows<
  { id: string; name: string },
  { id: string; name: string; createdOn: string; stoppedPeriods: readonly StoppedPeriod[] },
  { id: string; name: string; achievedOn: string | null }
>;

function rows(more: Partial<Rows> = {}): Rows {
  return {
    areas: [],
    ratings: [],
    habits: [],
    checkInDays: new Map(),
    goals: [],
    stepsDoneAt: [],
    ...more,
  };
}

describe('reviewSummary', () => {
  it('gives each Life area rated in the month its change against the previous month', () => {
    const summary = reviewSummary(
      '2026-11',
      rows({
        areas: [health, work, money],
        ratings: [
          { lifeAreaId: 'a1', month: '2026-11', value: 7 },
          { lifeAreaId: 'a1', month: '2026-10', value: 5 },
          { lifeAreaId: 'a2', month: '2026-11', value: 4 },
          { lifeAreaId: 'a2', month: '2026-10', value: 5 },
          { lifeAreaId: 'a3', month: '2026-10', value: 6 },
        ],
      }),
    );

    expect(summary.ratings).toEqual([
      { area: health, value: 7, change: 2 },
      { area: work, value: 4, change: -1 },
    ]);
  });

  it('gives an unchanged rating a change of 0, and one without a previous rating none', () => {
    const summary = reviewSummary(
      '2027-01',
      rows({
        areas: [health, work],
        ratings: [
          { lifeAreaId: 'a1', month: '2027-01', value: 7 },
          { lifeAreaId: 'a1', month: '2026-12', value: 7 },
          { lifeAreaId: 'a2', month: '2027-01', value: 3 },
        ],
      }),
    );

    expect(summary.ratings).toEqual([
      { area: health, value: 7, change: 0 },
      { area: work, value: 3, change: null },
    ]);
  });

  it('counts each Habit’s Check-ins dated in the month, leaving out Habits created after it', () => {
    const summary = reviewSummary(
      '2026-10',
      rows({
        habits: [run, read],
        checkInDays: new Map([
          ['h1', ['2026-09-30', '2026-10-01', '2026-10-31', '2026-11-01', '2026-10-15']],
        ]),
      }),
    );

    expect(summary.habits).toEqual([{ habit: run, checkIns: 3 }]);
  });

  it('counts a Habit created in the month, with no Check-ins as 0', () => {
    const summary = reviewSummary('2026-11', rows({ habits: [run, read] }));

    expect(summary.habits).toEqual([
      { habit: run, checkIns: 0 },
      { habit: read, checkIns: 0 },
    ]);
  });

  it('leaves out a Habit stopped for the whole month with no Check-ins in it', () => {
    const stopped = (n: number, name: string, stoppedPeriods: StoppedPeriod[]) => ({
      id: `h${String(n)}`,
      name,
      createdOn: '2026-09-01',
      stoppedPeriods,
    });
    const allMonth = stopped(3, 'Плавание', [{ from: '2026-10-20', to: '2026-12-02' }]);
    const exactly = stopped(7, 'Бассейн', [{ from: '2026-11-01', to: '2026-11-30' }]);
    const stillStopped = stopped(4, 'Йога', [{ from: '2026-11-01', to: null }]);
    const partly = stopped(5, 'Растяжка', [{ from: '2026-11-02', to: null }]);
    const checkedIn = stopped(6, 'Зарядка', [{ from: '2026-11-01', to: '2026-11-30' }]);
    const summary = reviewSummary(
      '2026-11',
      rows({
        habits: [allMonth, exactly, stillStopped, partly, checkedIn],
        checkInDays: new Map([['h6', ['2026-11-01']]]),
      }),
    );

    expect(summary.habits).toEqual([
      { habit: partly, checkIns: 0 },
      { habit: checkedIn, checkIns: 1 },
    ]);
  });

  it('lists the Goals achieved in the month', () => {
    const marathon = { id: 'g1', name: 'Марафон', achievedOn: '2026-11-30' };
    const book = { id: 'g2', name: 'Книга', achievedOn: '2026-11-01' };
    const summary = reviewSummary(
      '2026-11',
      rows({
        goals: [
          marathon,
          { id: 'g3', name: 'Плавать', achievedOn: '2026-12-01' },
          { id: 'g4', name: 'Вес', achievedOn: null },
          book,
          { id: 'g5', name: 'Английский', achievedOn: '2026-10-31' },
        ],
      }),
    );

    expect(summary.achieved).toEqual([marathon, book]);
  });

  it('counts the steps done in the month by the device’s calendar', () => {
    const summary = reviewSummary(
      '2026-11',
      rows({
        stepsDoneAt: [
          new Date(2026, 9, 31, 23, 59).getTime(),
          new Date(2026, 10, 1, 0, 0).getTime(),
          new Date(2026, 10, 30, 23, 59).getTime(),
          new Date(2026, 11, 1, 0, 0).getTime(),
        ],
      }),
    );

    expect(summary.stepsDone).toBe(2);
  });
});
