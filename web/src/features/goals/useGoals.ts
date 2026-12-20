import { useCallback } from 'react';
import { goalListWrite } from '@/features/lists';
import { ApiError } from '@/shared/api';
import { dayOf } from '@/shared/dates';
import { byId, upsertRow, upsertRows, useSyncedRows, type RowWrite } from '@/shared/sync';
import { parseDecimal, type GoalNumbers } from './goalRules';

/** The Goal status (GLOSSARY), in the order the hub lists them. */
export const GOAL_STATUSES = ['ACTIVE', 'PAUSED', 'ACHIEVED', 'DROPPED'] as const;
export type GoalStatus = (typeof GOAL_STATUSES)[number];

/**
 * How a Goal's progress is counted (GLOSSARY "Progress kind"), in the order «Как считать» offers
 * them.
 */
export const PROGRESS_KINDS = ['NUMBER', 'FROM_HABIT', 'BY_TASKS', 'NONE'] as const;
export type ProgressKind = (typeof PROGRESS_KINDS)[number];

/** A Goal (GLOSSARY): the Member's Goal for one calendar year. */
export interface Goal {
  id: string;
  memberId: string;
  year: number;
  name: string;
  why: string | null;
  /** `null`: «Без сферы». May name a Life area deleted here before the server's copy arrives. */
  lifeAreaId: string | null;
  status: GoalStatus;
  /** `YYYY-MM-DD`: the day it became ACHIEVED; `null` otherwise. */
  achievedOn: string | null;
  progressKind: ProgressKind;
  /** A NUMBER Goal's numbers, and a FROM_HABIT Goal's `target`; `null` for the others. */
  start: number | null;
  target: number | null;
  current: number | null;
  unit: string | null;
  /** The Habit a FROM_HABIT Goal counts the Check-ins of; `null` for the others. */
  habitId: string | null;
  /** When it was created (ISO), by the server; this device's time until its copy arrives. */
  createdAt: string;
}

/** A NUMBER Goal: its numbers are there. */
export type NumberGoal = Goal & GoalNumbers & { progressKind: 'NUMBER' };

export function isNumberGoal(goal: Goal): goal is NumberGoal {
  return goal.progressKind === 'NUMBER';
}

/** A FROM_HABIT Goal: the Check-ins of its Habit in its year, `target` of them. */
export type FromHabitGoal = Goal & { progressKind: 'FROM_HABIT'; habitId: string; target: number };

export function isFromHabitGoal(goal: Goal): goal is FromHabitGoal {
  return goal.progressKind === 'FROM_HABIT';
}

/**
 * What the «Новая цель» sheet writes; `numbers` only for a NUMBER Goal, `fromHabit` only for a
 * FROM_HABIT one.
 */
export interface NewGoal {
  year: number;
  name: string;
  why: string;
  lifeAreaId: string | null;
  progressKind: ProgressKind;
  numbers?: { start: number; target: number; unit: string };
  fromHabit?: { habitId: string; target: number };
}

/**
 * The write that creates a Goal: ACTIVE, texts trimmed, a blank «Зачем» or unit none, a Number's
 * current value at its start, a From habit's Habit and target. The server sets `createdAt`; until
 * its copy arrives, this device's.
 */
export function newGoalWrite(id: string, goal: NewGoal): RowWrite {
  const why = goal.why.trim();
  const unit = goal.numbers?.unit.trim() ?? '';
  return {
    table: 'goal',
    id,
    fields: {
      year: goal.year,
      name: goal.name.trim(),
      ...(why !== '' && { why }),
      ...(goal.lifeAreaId !== null && { lifeAreaId: goal.lifeAreaId }),
      status: 'ACTIVE',
      progressKind: goal.progressKind,
      ...(goal.numbers !== undefined && {
        start: goal.numbers.start,
        target: goal.numbers.target,
        current: goal.numbers.start,
        ...(unit !== '' && { unit }),
      }),
      ...(goal.fromHabit !== undefined && {
        habitId: goal.fromHabit.habitId,
        target: goal.fromHabit.target,
      }),
    },
    local: { createdAt: new Date().toISOString() },
  };
}

/** By creation, ties by id, so every device agrees. */
function inOrder(goals: Goal[]): Goal[] {
  return [...goals].sort((a, b) =>
    a.createdAt < b.createdAt ? -1 : a.createdAt > b.createdAt ? 1 : byId(a, b),
  );
}

/** A new Goal's id, made on the device (S3) once when its sheet opens. */
export function newGoalId(): string {
  return crypto.randomUUID();
}

/**
 * The Member's Goals and every change to them: reads the local store and writes through the
 * Outbox (S4), so it works the same offline. Each write sends only what it changes (Last write
 * wins per field). The server sets `createdAt`, and clears `achievedOn` when a Goal leaves
 * ACHIEVED; until its copy arrives the local row has this device's. Deleting a Goal deletes its
 * Goal list on the server; the local one goes when the Goal's tombstone arrives
 * (`DEPENDENT_TABLES`).
 */
export function useGoals() {
  const { load, save, remove: removeRow } = useSyncedRows<Goal>('goal', inOrder);

  /**
   * Creates it ACTIVE, then its Goal list (every Goal has one), both in one Outbox batch; texts
   * trimmed, a blank «Зачем» or unit is none.
   */
  const create = useCallback(async (id: string, goal: NewGoal) => {
    await upsertRows([newGoalWrite(id, goal), goalListWrite(id)]);
  }, []);

  /** Renames it, trimmed; resolves with the name as saved. */
  const rename = useCallback(
    async (goal: Goal, name: string): Promise<string> => {
      const trimmed = name.trim();
      await save(goal.id, { name: trimmed });
      return trimmed;
    },
    [save],
  );

  /** Sets its «Зачем», trimmed; blank clears it. Resolves with the text as saved. */
  const setWhy = useCallback(
    async (goal: Goal, why: string): Promise<string> => {
      const trimmed = why.trim();
      await save(goal.id, { why: trimmed === '' ? null : trimmed });
      return trimmed;
    },
    [save],
  );

  /** Puts it in a Life area, or in none (`null`). */
  const moveTo = useCallback(
    async (goal: Goal, lifeAreaId: string | null) => {
      await save(goal.id, { lifeAreaId });
      return lifeAreaId;
    },
    [save],
  );

  /**
   * Sets its status. Becoming ACHIEVED sends today by the device's date as `achievedOn`, so a Goal
   * achieved offline counts in the month it was achieved in, whenever it is pushed; staying
   * ACHIEVED keeps its day, leaving it clears it (here until the server's copy arrives).
   */
  const setStatus = useCallback(
    async (goal: Goal, status: GoalStatus) => {
      if (status === 'ACHIEVED' && goal.status !== 'ACHIEVED') {
        await save(goal.id, { status, achievedOn: dayOf(new Date()) });
      } else {
        const achievedOn = status === 'ACHIEVED' ? goal.achievedOn : null;
        await upsertRow('goal', goal.id, { status }, { achievedOn });
      }
      return status;
    },
    [save],
  );

  /**
   * Sets a NUMBER Goal's current value as the Member typed it (`parseDecimal`); resolves with the
   * number saved. Text that is no number is rejected as a `value.invalid` field error, unsaved.
   */
  const setCurrent = useCallback(
    async (goal: Goal, text: string): Promise<number> => {
      const current = parseDecimal(text);
      if (current === undefined) {
        throw new ApiError(400, 'validation.failed', {
          errors: [{ field: 'current', code: 'value.invalid' }],
        });
      }
      await save(goal.id, { current });
      return current;
    },
    [save],
  );

  const remove = useCallback(
    async (goal: Goal) => {
      await removeRow(goal.id);
    },
    [removeRow],
  );

  return { load, create, rename, setWhy, moveTo, setStatus, setCurrent, remove };
}
