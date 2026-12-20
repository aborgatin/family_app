import { useCallback } from 'react';
import { useGoalListCopy } from '@/features/lists';
import { upsertRows } from '@/shared/sync';
import { isFromHabitGoal, isNumberGoal, newGoalId, newGoalWrite, type Goal } from './useGoals';

/**
 * Carrying a Goal over to next year (spec #151 "Carry-over"): resolves with the id of a new ACTIVE
 * Goal for `year + 1` with the same name, «Зачем», Life area, Progress kind, target and unit, a
 * Number starting at the original's current value, a From habit counting the same Habit; written
 * in one Outbox batch with its Goal list and the copies of the original's open steps
 * (`useGoalListCopy`). The original is left as it is.
 */
export function useCarryOver(): (goal: Goal) => Promise<string> {
  const copyGoalList = useGoalListCopy();
  return useCallback(
    async (goal) => {
      const id = newGoalId();
      const write = newGoalWrite(id, {
        year: goal.year + 1,
        name: goal.name,
        why: goal.why ?? '',
        lifeAreaId: goal.lifeAreaId,
        progressKind: goal.progressKind,
        ...(isNumberGoal(goal) && {
          numbers: { start: goal.current, target: goal.target, unit: goal.unit ?? '' },
        }),
        ...(isFromHabitGoal(goal) && { fromHabit: { habitId: goal.habitId, target: goal.target } }),
      });
      await upsertRows([write, ...copyGoalList(goal.id, id)]);
      return id;
    },
    [copyGoalList],
  );
}
