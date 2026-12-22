import { useCallback, useMemo, useState } from 'react';
import { useRows } from '@/shared/sync';
import { assignable } from './assignees';
import type { Item, List } from './listTypes';
import { isGoalList } from './useGoalLists';
import { inListOrder, setItemDone } from './useItems';
import { useLists } from './useLists';

/** A todo item with a Due date, and the List it is on. */
export interface DueItem {
  item: Item;
  list: List;
  /** The List's name; a Goal list's is its Goal's (its own is never shown). */
  listName: string;
}

interface DueItemsOptions {
  /** The Member on this device: items assigned to the other one are left out. */
  memberId: string | undefined;
  /** The device's day, `YYYY-MM-DD`. */
  today: string;
  /**
   * The names of the Goals whose steps count, by Goal id: the active ones while the Goals switch is
   * on, as for Reminders. The other Goal lists are left out.
   */
  activeGoalNames: ReadonlyMap<string, string>;
}

/** What `useDueItems` found. */
interface DueItems {
  /** Due today or overdue, the oldest first. */
  due: DueItem[];
  /** The nearest Goal step that isn't due yet (`isSooner`), if any. */
  nextStep: DueItem | undefined;
}

/** Nothing ticked. */
const NONE: ReadonlySet<string> = new Set();

/**
 * The todo items this Member has to do today (Home «Сегодня», #209): open, due on `today` or
 * overdue, assigned to them or to nobody, from every Todo list they see, Child lists included and
 * the Goal lists of `activeGoalNames`. In a Todo list's order (`inListOrder`): the oldest Due date
 * first, on one day by time, those without a time last. With them, the nearest step of those Goals
 * that isn't due yet. `items` is `undefined` until the first local read. Follows local writes and
 * pulls.
 *
 * `setDone` ticks an item as its List does (`setItemDone`). One ticked with it stays in its place,
 * so a wrong tick can be undone, for as long as the screen using this hook is open and `today` is
 * the same day.
 */
export function useDueItems({ memberId, today, activeGoalNames }: DueItemsOptions): {
  items: DueItems | undefined;
  setDone: (item: Item, done: boolean) => void;
} {
  const { load } = useLists();
  const rows = useRows('item') as Item[] | undefined;
  const [ticked, setTicked] = useState({ day: today, ids: NONE });
  const tickedToday = ticked.day === today ? ticked.ids : NONE;

  const setDone = useCallback(
    (item: Item, done: boolean) => {
      // An unticked one stays too: it is open again only once the store has it.
      setTicked(({ day, ids }) => ({
        day: today,
        ids: new Set([...(day === today ? ids : NONE), item.id]),
      }));
      void setItemDone(item, done);
    },
    [today],
  );

  const items = useMemo(() => {
    if (load.status !== 'ready' || rows === undefined) return undefined;
    const lists = new Map(
      load.value.filter((list) => list.kind === 'TODO').map((list) => [list.id, list]),
    );
    const due: DueItem[] = [];
    let nextStep: DueItem | undefined;
    for (const item of inListOrder(rows, 'TODO')) {
      const list = lists.get(item.listId);
      if (list === undefined || item.dueDate == null) continue;
      if (item.done && !tickedToday.has(item.id)) continue;
      const listName = isGoalList(list) ? activeGoalNames.get(list.goalId) : list.name;
      if (listName === undefined || !isFor(memberId, item, list)) continue;
      if (item.dueDate <= today) due.push({ item, list, listName });
      else if (isGoalList(list) && (nextStep === undefined || isSooner(item, nextStep.item))) {
        nextStep = { item, list, listName };
      }
    }
    return { due, nextStep };
  }, [load, rows, memberId, today, activeGoalNames, tickedToday]);

  return { items, setDone };
}

/**
 * Whether step `a` is nearer than `b`: by day, then by time, one without a time before that day's
 * times (a checkpoint of the whole day), unlike in a List.
 */
function isSooner(a: Item, b: Item): boolean {
  const key = (item: Item) => `${item.dueDate ?? ''} ${item.dueTime ?? ''}`;
  return key(a) < key(b);
}

/** Whether the item is the Member's to do: theirs or nobody's (`assignable`: a Private list's is). */
function isFor(memberId: string | undefined, item: Item, list: List): boolean {
  return !assignable(list) || item.assigneeId == null || item.assigneeId === memberId;
}
