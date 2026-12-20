import { useMemo } from 'react';
import { useRows, type RowWrite } from '@/shared/sync';
import type { PageBack } from '@/shared/ui';
import type { Item, List } from './listTypes';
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
  const goalLists = useGoalLists();
  const items = useRows('item') as Item[] | undefined;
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
 * Where a Goal list's screens go back to: its Goal page, titled with the Goal's name once known.
 * Given by the app from the goals feature, which lists doesn't import; `undefined` only for no Goal
 * (`goalId` undefined: an ordinary List). A hook, called on every render, with or without a Goal.
 */
export type GoalHome = (goalId: string | undefined) => PageBack | undefined;
