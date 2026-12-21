import { Outlet } from 'react-router';
import { LinkStateScope } from '@/shared/ui';
import { LISTS_PATH } from './listPaths';
import { useListOrigin } from './useListBack';

/** Whether a path is one of a List's screens (`/lists/:listId…`), not «Списки» itself. */
function isListScreen(path: string): boolean {
  return path.startsWith(`${LISTS_PATH}/`);
}

/**
 * The layout route of a List's screens (the List, an Item, «Выполненные ранее», List settings,
 * «Категории»): every link and back link among them passes on where the List was opened from
 * (`useListOrigin`, a `LinkStateScope`), so the List keeps going back there; a link leaving them
 * (back to Home, «Списки» or a Child page) takes nothing along.
 */
export function ListScreens() {
  return (
    <LinkStateScope state={useListOrigin()} covers={isListScreen}>
      <Outlet />
    </LinkStateScope>
  );
}
