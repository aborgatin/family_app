import type { ReactNode } from 'react';
import { Outlet } from 'react-router';
import { NavBarRegistry, OfflineCorner } from './OfflineIndicator';
import { useMountCount } from './mountRegistry';

/**
 * The frame every screen renders in (a layout route in `app/routes.tsx`). Today it holds one
 * content pane as wide as the window, and each `Page` centres its own column in it.
 *
 * It also owns the offline indicator's fallback spot: screens without a nav bar (auth, start-up
 * error) get it in the same top-right corner; a `Page` shows it in its own nav bar.
 *
 * `children` float over every screen (the app's `Toast`).
 */
export function AppShell({ children }: { children?: ReactNode }) {
  const navBars = useMountCount();

  return (
    <NavBarRegistry value={navBars.register}>
      <div className="flex min-h-dvh">
        <div className="min-w-0 flex-1">
          <Outlet />
        </div>
      </div>
      <OfflineCorner navBarShown={navBars.shown} />
      {children}
    </NavBarRegistry>
  );
}
