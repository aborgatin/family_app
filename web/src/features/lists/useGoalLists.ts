import { useCallback, useMemo } from 'react';
import { useRows, type RowWrite } from '@/shared/sync';
import type { PageBack } from '@/shared/ui';
import type { Item, List } from './listTypes';
import { compare, sortableTime } from './itemKeys';
import { newItemId } from './useItems';
import { newListId, useLists } from './useLists';

/*
 * Goal lists (spec #151, ticket #158): every Goal's steps («Задачи»), a Private Todo list made with
 * the Goal and tied to it for good. The pull brings only the Member's own. They are left out of
 * Home and the Child page and shown only on their Goal page; their Items have no Repeat.
 */

/** The name a Goal list is created with: required by the server, never shown in the app. */
const GOAL_LIST_NAME = 'Задачи';

/**
 * The write that creates the Goal's Goal list, for the batch that creates the Goal (`upsertRows`):
 * after the Goal, so the server knows the Goal by then, and in the same transaction, so neither is
 * left without the other in the Outbox.
 */
export function goalListWrite(goalId: string): RowWrite {
  return {
    table: 'list',
    id: newListId(),
    fields: { name: GOAL_LIST_NAME, kind: 'TODO', visibility: 'PRIVATE', goalId },
  };
}

/**
 * Carrying a Goal over (spec #151 "Carry-over"): `copy(fromGoalId, toGoalId)` makes the writes of
 * the new Goal's Goal list (`goalListWrite`) followed by copies of the open steps of the old one,
 * in the order they were added, with their text and Description but no Due date; for the batch
 * that creates the new Goal, after it. Reads this device's rows.
 */
export function useGoalListCopy(): (fromGoalId: string, toGoalId: string) => RowWrite[] {
  const { goalLists, items } = useGoalListRows();
  return useCallback(
    (fromGoalId, toGoalId) => {
      const listWrite = goalListWrite(toGoalId);
      const from = goalLists?.get(fromGoalId);
      const open = (items ?? [])
        .filter((item) => item.listId === from?.id && !item.done)
        .sort(
          (a, b) =>
            compare(sortableTime(a.createdAt), sortableTime(b.createdAt)) || compare(a.id, b.id),
        );
      return [
        listWrite,
        ...open.map((item): RowWrite => ({
          table: 'item',
          id: newItemId(),
          fields: {
            listId: listWrite.id,
            text: item.text,
            ...(item.description != null && { description: item.description }),
          },
        })),
      ];
    },
    [goalLists, items],
  );
}

/** Whether the List holds a Goal's steps. */
export function isGoalList(list: List): list is List & { goalId: string } {
  return typeof list.goalId === 'string';
}

/** The Goal list of each Goal, by Goal id; `undefined` until the first local read. */
export function useGoalLists(): ReadonlyMap<string, List> | undefined {
  const { load } = useLists();
  return useMemo(() => {
    if (load.status !== 'ready') return undefined;
    const byGoal = new Map<string, List>();
    for (const list of load.value) {
      if (isGoalList(list)) byGoal.set(list.goalId, list);
    }
    return byGoal;
  }, [load]);
}

/**
 * What the Goal-list hooks read: each Goal's Goal list (`useGoalLists`) and this device's items,
 * each `undefined` until its first local read.
 */
function useGoalListRows(): {
  goalLists: ReadonlyMap<string, List> | undefined;
  items: Item[] | undefined;
} {
  return { goalLists: useGoalLists(), items: useRows('item') as Item[] | undefined };
}

/** How many of a Goal's steps are Done, out of all of them (hidden ones included). */
export interface GoalSteps {
  done: number;
  all: number;
}

/**
 * Each Goal's steps counted, by Goal id: Done ones out of all, those «Скрыть» hid among them; a
 * Goal without a Goal list, or with an empty one, counts 0 of 0. `undefined` until the first local
 * read. Follows local writes and pulls.
 */
export function useGoalSteps(): ReadonlyMap<string, GoalSteps> | undefined {
  const { goalLists, items } = useGoalListRows();
  return useMemo(() => {
    if (goalLists === undefined || items === undefined) return undefined;
    const goalOfList = new Map([...goalLists].map(([goalId, list]) => [list.id, goalId]));
    const counts = new Map<string, GoalSteps>();
    for (const goalId of goalLists.keys()) counts.set(goalId, { done: 0, all: 0 });
    for (const item of items) {
      const goalId = goalOfList.get(item.listId);
      const count = goalId === undefined ? undefined : counts.get(goalId);
      if (count === undefined) continue;
      count.all += 1;
      if (item.done) count.done += 1;
    }
    return counts;
  }, [goalLists, items]);
}

/**
 * When each Done step of every Goal list was done (ms): its done at from the server, or, until the
 * server's copy arrives, when this device ticked it off. `undefined` until the first local read.
 * Follows local writes and pulls.
 */
export function useGoalStepsDoneAt(): readonly number[] | undefined {
  const { goalLists, items } = useGoalListRows();
  return useMemo(() => {
    if (goalLists === undefined || items === undefined) return undefined;
    const listIds = new Set([...goalLists.values()].map((list) => list.id));
    return items.flatMap((item) => {
      if (!item.done || !listIds.has(item.listId)) return [];
      const doneAt = item.doneAt == null ? item.doneHereAt : Date.parse(item.doneAt);
      return doneAt === undefined ? [] : [doneAt];
    });
  }, [goalLists, items]);
}

/**
 * Where a Goal list's screens go back to: its Goal page, titled with the Goal's name once known.
 * Given by the app from the goals feature, which lists doesn't import; `undefined` only for no Goal
 * (`goalId` undefined: an ordinary List). A hook, called on every render, with or without a Goal.
 */
export type GoalHome = (goalId: string | undefined) => PageBack | undefined;

/** A Goal's open step with a Due date: its text and its day (`YYYY-MM-DD`). */
export interface GoalCheckpoint {
  text: string;
  dueDate: string;
}

/**
 * The earliest open step with a Due date in the Goal lists of these Goals, overdue ones included
 * (by day, then time, a day without a time first); `undefined` with none, and until the first
 * local read. Follows local writes and pulls.
 */
export function useNextCheckpoint(goalIds: ReadonlySet<string>): GoalCheckpoint | undefined {
  const { goalLists, items } = useGoalListRows();
  return useMemo(() => {
    if (goalLists === undefined || items === undefined) return undefined;
    const listIds = new Set(
      [...goalLists].filter(([goalId]) => goalIds.has(goalId)).map(([, list]) => list.id),
    );
    let next: Item | undefined;
    for (const item of items) {
      if (item.done || item.dueDate == null || !listIds.has(item.listId)) continue;
      if (next === undefined || dueKey(item) < dueKey(next)) next = item;
    }
    return next?.dueDate == null ? undefined : { text: next.text, dueDate: next.dueDate };
  }, [goalLists, items, goalIds]);
}

/** A Due date in order: the day, then the time, none first. */
function dueKey(item: Item): string {
  return `${item.dueDate ?? ''} ${item.dueTime ?? ''}`;
}
