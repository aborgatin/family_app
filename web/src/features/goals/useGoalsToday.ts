import { useMemo } from 'react';
import { dayOf } from '@/shared/dates';
import { doneForToday } from './habitRules';
import { monthToRate } from './reviewMonth';
import { useAreaRatings } from './useAreaRatings';
import { useCheckIns } from './useCheckIns';
import { useGoals } from './useGoals';
import { useGoalsSwitch } from './useGoalsSwitch';
import { useHabits } from './useHabits';

/** What Goals ask of the Member today (Home «Сегодня», #209). */
export interface GoalsToday {
  /** The names of the ACTIVE Goals, by id: only their steps count today. */
  activeGoalNames: ReadonlyMap<string, string>;
  /** How many of the active Habits are done (`doneForToday`), out of all of them. */
  habits: { done: number; all: number };
  /** The month to rate, `YYYY-MM` (`monthToRate`), if any. */
  toRate: string | undefined;
}

/** Nothing is asked: the Goals switch is off. */
const NOTHING: GoalsToday = {
  activeGoalNames: new Map(),
  habits: { done: 0, all: 0 },
  toRate: undefined,
};

/**
 * What Goals ask of the Member on `now`'s day, from the local store: nothing while the Goals switch
 * is off, `undefined` until everything it takes is read, so that nothing flashes. Follows local
 * writes and pulls.
 */
export function useGoalsToday(now: Date): GoalsToday | undefined {
  const { enabled } = useGoalsSwitch();
  const goals = useGoals().load;
  const habits = useHabits().load;
  const { load: checkIns, daysByHabit } = useCheckIns();
  const ratings = useAreaRatings().load;

  return useMemo(() => {
    if (enabled === undefined) return undefined;
    if (!enabled) return NOTHING;
    if (
      goals.status !== 'ready' ||
      habits.status !== 'ready' ||
      checkIns.status !== 'ready' ||
      ratings.status !== 'ready'
    ) {
      return undefined;
    }
    const today = dayOf(now);
    const active = habits.value.filter((habit) => !habit.stopped);
    return {
      activeGoalNames: new Map(
        goals.value.filter((goal) => goal.status === 'ACTIVE').map((goal) => [goal.id, goal.name]),
      ),
      habits: {
        done: active.filter((habit) => doneForToday(habit, daysByHabit.get(habit.id) ?? [], today))
          .length,
        all: active.length,
      },
      toRate: monthToRate(now, new Set(ratings.value.map((rating) => rating.month))),
    };
  }, [enabled, goals, habits, checkIns, daysByHabit, ratings, now]);
}
