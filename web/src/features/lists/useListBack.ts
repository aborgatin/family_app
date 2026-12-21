import { useTranslation } from 'react-i18next';
import { useLocation } from 'react-router';
import { childPath, useChild } from '@/features/children';
import type { PageBack } from '@/shared/ui';
import { childIdOf } from './listGroups';
import { LISTS_PATH } from './listPaths';
import type { List } from './listTypes';

/**
 * The history state of a link to a List screen opened from Home (`ListRow`'s `state`): its
 * screen then goes back to Home.
 */
export const OPENED_FROM_HOME = { listOpenedFrom: 'home' } as const;

/**
 * Where the List screen on show, or one of its inner screens (an Item, «Выполненные ранее», List
 * settings, «Категории»), was opened from: `OPENED_FROM_HOME`, or `undefined` for «Списки» or
 * directly. `ListScreens` passes it on to every link between the List's screens, so the List keeps
 * going back where it was opened from.
 */
export function useListOrigin(): typeof OPENED_FROM_HOME | undefined {
  const state: unknown = useLocation().state;
  return openedFromHome(state) ? OPENED_FROM_HOME : undefined;
}

/**
 * Home («Семья») as the back of a screen opened from Home (`useListOrigin`; «Закреплённые»): a
 * List screen, or the Goal page a pinned Goal list opens; `undefined` when opened another way.
 */
export function useOpenedFromHomeBack(homePath: string): PageBack | undefined {
  const { t } = useTranslation();
  return useListOrigin() === undefined ? undefined : { to: homePath, title: t('app.name') };
}

/**
 * Where the List screen goes back to, and where the app goes once the List is deleted: Home
 * («Семья») for a List opened from Home (`useListOrigin`; «Закреплённые»), a Child list included;
 * otherwise a Child list's Child page (titled with the Child's name); «Списки» for any other List
 * opened there or directly (a push message, a typed URL).
 */
export function useListBack(list: List | undefined, homePath: string): PageBack {
  const { t } = useTranslation();
  const homeBack = useOpenedFromHomeBack(homePath);
  const childId = list === undefined ? undefined : childIdOf(list);
  const { child } = useChild(childId);
  if (homeBack !== undefined) return homeBack;
  if (childId !== undefined) {
    return { to: childPath(childId), title: child?.name ?? t('children.title') };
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
