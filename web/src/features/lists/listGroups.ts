import type { List } from './listTypes';
import { isGoalList } from './useGoalLists';

/** The Child a Child list is about; `undefined` for any other List. */
export function childIdOf(list: Pick<List, 'childId'>): string | undefined {
  return list.childId ?? undefined;
}

/**
 * Whether the List is one of the family's own Lists, which «Списки» shows: not a Child list (on
 * its Child page) nor a Goal list (on its Goal page).
 */
export function isFamilyList(list: List): boolean {
  return childIdOf(list) === undefined && !isGoalList(list);
}

/** `lists` split by Visibility, each keeping its order: the Shared ones, then the Member's Private. */
export function byVisibility(lists: readonly List[]): { shared: List[]; mine: List[] } {
  return {
    shared: lists.filter((list) => list.visibility === 'SHARED'),
    mine: lists.filter((list) => list.visibility === 'PRIVATE'),
  };
}
