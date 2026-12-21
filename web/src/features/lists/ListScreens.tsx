import { Outlet } from 'react-router';
import { LinkStateScope } from '@/shared/ui';
import { useListOrigin } from './useListBack';

/**
 * The layout route of a List's screens (the List, an Item, «Выполненные ранее», List settings,
 * «Категории»): every link and back link among them passes on where the List was opened from
 * (`useListOrigin`, a `LinkStateScope`), so the List keeps going back there.
 */
export function ListScreens() {
  return (
    <LinkStateScope state={useListOrigin()}>
      <Outlet />
    </LinkStateScope>
  );
}
