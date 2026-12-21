import { useTranslation } from 'react-i18next';
import { useLocation } from 'react-router';
import { childPath, useChild } from '@/features/children';
import type { PageBack } from '@/shared/ui';
import { LISTS_PATH } from './listPaths';
import type { List } from './listTypes';

/**
 * Where a List lives, which is where the app goes once the List is deleted: the Child page for a
 * Child list (titled with the Child's name), Home for every other List (and while the List isn't
 * there).
 */
export function useListHome(list: List | undefined, homePath: string): PageBack {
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
 * Where the List screen goes back to: a Child list's Child page; Home for a List opened from Home
 * (`OPENED_FROM_HOME`); «Списки» for one opened there or directly (a push message, a typed URL,
 * back from its own settings).
 */
export function useListBack(list: List | undefined, homePath: string): PageBack {
  const { t } = useTranslation();
  const state: unknown = useLocation().state;
  const home = useListHome(list, homePath);
  if ((list?.childId ?? undefined) !== undefined || openedFromHome(state)) {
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
