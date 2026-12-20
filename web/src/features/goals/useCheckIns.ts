import { useCallback, useMemo } from 'react';
import { byId, useSyncedRows } from '@/shared/sync';
import { checkInId } from './habitRules';
import type { Habit } from './useHabits';

/** A Check-in (GLOSSARY): a Habit done on one day. */
export interface CheckIn {
  id: string;
  memberId: string;
  habitId: string;
  /** `YYYY-MM-DD`, as written. */
  day: string;
}

function inOrder(checkIns: CheckIn[]): CheckIn[] {
  return [...checkIns].sort(byId);
}

/**
 * The Member's Check-ins and checking a Habit in: reads the local store and writes through the
 * Outbox (S4), so it works the same offline. One Check-in per Habit and day, its id from both
 * (`checkInId`): unchecking deletes it, checking in again restores the same row.
 */
export function useCheckIns() {
  const { load, save, remove } = useSyncedRows<CheckIn>('check_in', inOrder);

  /** The days each Habit was checked in, by Habit id. */
  const daysByHabit = useMemo(() => {
    const days = new Map<string, string[]>();
    if (load.status === 'ready') {
      for (const { habitId, day } of load.value) {
        days.set(habitId, [...(days.get(habitId) ?? []), day]);
      }
    }
    return days;
  }, [load]);

  /** Checks `habit` in on `day` (`YYYY-MM-DD`), or unchecks it (`false`). */
  const checkIn = useCallback(
    async (habit: Habit, day: string, checked: boolean) => {
      const id = checkInId(habit.id, day);
      if (checked) await save(id, { habitId: habit.id, day });
      else await remove(id);
    },
    [remove, save],
  );

  return { load, daysByHabit, checkIn };
}
