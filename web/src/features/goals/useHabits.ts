import { useCallback } from 'react';
import { dayOf } from '@/shared/dates';
import { byId, upsertRow, useSyncedRows } from '@/shared/sync';
import type { HabitPeriod, StoppedPeriod } from './habitRules';

/** A Habit (GLOSSARY): something the Member means to do N times per day, week or month. */
export interface Habit {
  id: string;
  memberId: string;
  name: string;
  /** `null`: «Без сферы». May name a Life area deleted here before the server's copy arrives. */
  lifeAreaId: string | null;
  period: HabitPeriod;
  timesPerPeriod: number;
  stopped: boolean;
  /** The days it was stopped, oldest first; the last one open (`to: null`) while it is stopped. */
  stoppedPeriods: StoppedPeriod[];
  /** `YYYY-MM-DD`: the day it was created, on the device that created it (for the Streak). */
  createdOn: string;
  /** When it was created (ISO), by the server; this device's time until its copy arrives. */
  createdAt: string;
}

/** What the «Новая привычка» sheet writes. */
export interface NewHabit {
  name: string;
  lifeAreaId: string | null;
  period: HabitPeriod;
  timesPerPeriod: number;
}

/** By creation, ties by id, so every device agrees. */
function inOrder(habits: Habit[]): Habit[] {
  return [...habits].sort((a, b) =>
    a.createdAt < b.createdAt ? -1 : a.createdAt > b.createdAt ? 1 : byId(a, b),
  );
}

/** A new Habit's id, made on the device (S3) once when its sheet opens. */
export function newHabitId(): string {
  return crypto.randomUUID();
}

/**
 * The Member's Habits and every change to them: reads the local store and writes through the
 * Outbox (S4), so it works the same offline. Stopping opens a stopped period today, resuming
 * closes it today; the Streak skips the periods they touch. Deleting a Habit deletes its
 * Check-ins on the server; the local ones go with its tombstone (`DEPENDENT_TABLES`).
 */
export function useHabits() {
  const { load, save, remove: removeRow } = useSyncedRows<Habit>('habit', inOrder);

  /** Creates it, not stopped (written out, so the local row has it too), created today; the name
   * trimmed. The server sets `createdAt`; until its copy arrives, this device's. */
  const create = useCallback(async (id: string, habit: NewHabit) => {
    const now = new Date();
    await upsertRow(
      'habit',
      id,
      {
        name: habit.name.trim(),
        ...(habit.lifeAreaId !== null && { lifeAreaId: habit.lifeAreaId }),
        period: habit.period,
        timesPerPeriod: habit.timesPerPeriod,
        stopped: false,
        stoppedPeriods: [],
        createdOn: dayOf(now),
      },
      { createdAt: now.toISOString() },
    );
  }, []);

  /** «Остановить»: stopped from today. */
  const stop = useCallback(
    async (habit: Habit) => {
      await save(habit.id, {
        stopped: true,
        stoppedPeriods: [...habit.stoppedPeriods, { from: dayOf(new Date()), to: null }],
      });
    },
    [save],
  );

  /** «Возобновить»: the stopped period that is open ends today. */
  const resume = useCallback(
    async (habit: Habit) => {
      const today = dayOf(new Date());
      await save(habit.id, {
        stopped: false,
        stoppedPeriods: habit.stoppedPeriods.map((period) =>
          period.to === null ? { ...period, to: today } : period,
        ),
      });
    },
    [save],
  );

  const remove = useCallback(
    async (habit: Habit) => {
      await removeRow(habit.id);
    },
    [removeRow],
  );

  return { load, create, stop, resume, remove };
}
