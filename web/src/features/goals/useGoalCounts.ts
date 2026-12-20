import { useCallback } from 'react';
import { useGoalSteps, type GoalSteps } from '@/features/lists';
import { checkInsIn } from './goalRules';
import { useCheckIns } from './useCheckIns';
import type { Goal } from './useGoals';
import { useHabits, type Habit } from './useHabits';

/** What a Goal's progress is counted from besides the Goal itself, as this device has it. */
export interface GoalCounts {
  /** Its Goal list's Done steps out of all (By tasks); 0 of 0 before they are read. */
  steps: GoalSteps;
  /** Its Habit's Check-ins dated in its year (From habit); 0 for another kind. */
  checkIns: number;
  /** The Habit it counts (From habit), once read and while it is here. */
  habit?: Habit;
}

/** Counted from nothing: a Goal without steps, Check-ins or Habit, or before they are read. */
export const NOTHING_COUNTED: GoalCounts = { steps: { done: 0, all: 0 }, checkIns: 0 };

/**
 * What each Goal's progress is counted from (`GoalCounts`), read from the local store: its Goal
 * list's steps, and its Habit with that Habit's Check-ins in the Goal's year.
 */
export function useGoalCounts(): (goal: Goal) => GoalCounts {
  const steps = useGoalSteps();
  const { daysByHabit } = useCheckIns();
  const habits = useHabits().load;
  return useCallback(
    (goal) => {
      const { habitId } = goal;
      return {
        steps: steps?.get(goal.id) ?? NOTHING_COUNTED.steps,
        checkIns: habitId === null ? 0 : checkInsIn(goal.year, daysByHabit.get(habitId) ?? []),
        ...(habits.status === 'ready' && {
          habit: habits.value.find((habit) => habit.id === habitId),
        }),
      };
    },
    [steps, daysByHabit, habits],
  );
}
