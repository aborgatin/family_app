import type { ReactNode } from 'react';
import { Outlet } from 'react-router';
import { NavBarRegistry, OfflineCorner } from './OfflineIndicator';
import { TabBarRegistry, TabBarShown } from './TabBar';
import { useMountCount } from './mountRegistry';

/**
 * The frame every screen renders in (a layout route in `app/routes.tsx`). Today it holds one
 * content pane as wide as the window, and each `Page` centres its own column in it. The tab bar
 * is not here: the two tab screens give their `Page` a `TabBar`.
 *
 * It also owns the offline indicator's fallback spot: screens without a nav bar (auth, start-up
 * error) get it in the same top-right corner; a `Page` shows it in its own nav bar.
 *
 * `children` float over every screen (the app's `Toast`); they and the screens (a `TileGrid`'s
 * `Toast`) know whether a `TabBar` is shown (`TabBarShown`), so they stay clear of it.
 */
export function AppShell({ children }: { children?: ReactNode }) {
  const navBars = useMountCount();
  const tabBars = useMountCount();

  return (
    <NavBarRegistry value={navBars.register}>
      <TabBarRegistry value={tabBars.register}>
        <TabBarShown value={tabBars.shown}>
          <div className="flex min-h-dvh">
            <div className="min-w-0 flex-1">
              <Outlet />
            </div>
          </div>
          <OfflineCorner navBarShown={navBars.shown} />
          {children}
        </TabBarShown>
      </TabBarRegistry>
    </NavBarRegistry>
  );
}
