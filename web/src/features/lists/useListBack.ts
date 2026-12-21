import { useTranslation } from 'react-i18next';
import { useLocation } from 'react-router';
import { childPath, useChild } from '@/features/children';
import type { PageBack } from '@/shared/ui';
import { LISTS_PATH } from './listPaths';
import type { List } from './listTypes';

/**
 * Where a List lives: the Child page for a Child list (titled with the Child's name), Home for
 * every other List (and while the List isn't there).
 */
function useListHome(list: List | undefined, homePath: string): PageBack {
  const { t } = useTranslation();
  const childId = list?.childId ?? undefined;
  const { child } = useChild(childId);
  if (childId === undefined) {
    return { to: homePath, title: t('app.name') };
  }
  return { to: childPath(childId), title: child?.name ?? t('children.title') };
}

/**
 * The history state of a link to a List screen opened from Home (`ListRow`'s `state`): its
 * screen then goes back to Home.
 */
export const OPENED_FROM_HOME = { listOpenedFrom: 'home' } as const;

/**
 * Where the List screen on show, or one of its inner screens (an Item, «Выполненные ранее», List
 * settings, «Категории»), was opened from: `OPENED_FROM_HOME`, or `undefined` for «Списки» or
 * directly. Every link between the List's screens passes it on as its `state`, so the List keeps
 * going back where it was opened from.
 */
export function useListOrigin(): typeof OPENED_FROM_HOME | undefined {
  const state: unknown = useLocation().state;
  return openedFromHome(state) ? OPENED_FROM_HOME : undefined;
}

/**
 * Where the List screen goes back to, and where the app goes once the List is deleted: a Child
 * list's Child page; Home for a List opened from Home (`useListOrigin`); «Списки» for one opened
 * there or directly (a push message, a typed URL).
 */
export function useListBack(list: List | undefined, homePath: string): PageBack {
  const { t } = useTranslation();
  const origin = useListOrigin();
  const home = useListHome(list, homePath);
  if ((list?.childId ?? undefined) !== undefined || origin !== undefined) {
    return home;
  }
  return { to: LISTS_PATH, title: t('lists.title') };
}

function openedFromHome(state: unknown): boolean {
  return (
    typeof state === 'object' &&
    state !== null &&
    'listOpenedFrom' in state &&
    state.listOpenedFrom === OPENED_FROM_HOME.listOpenedFrom
  );
}
