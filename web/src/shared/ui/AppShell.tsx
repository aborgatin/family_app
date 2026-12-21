import { useCallback, useState, type ReactNode } from 'react';
import { Outlet } from 'react-router';
import { NavBarRegistry, OfflineCorner } from './OfflineIndicator';
import { TabBarRegistry, TabBarShown } from './TabBar';

/** Counts what registers while mounted: `register` adds one and returns the call that removes it. */
function useRegistry() {
  const [count, setCount] = useState(0);
  const register = useCallback(() => {
    setCount((value) => value + 1);
    return () => {
      setCount((value) => value - 1);
    };
  }, []);
  return { shown: count > 0, register };
}

/**
 * The frame every screen renders in (a layout route in `app/routes.tsx`). Today it holds one
 * content pane as wide as the window, and each `Page` centres its own column in it. The tab bar
 * is not here: the two tab screens give their `Page` a `TabBar`.
 *
 * It also owns the offline indicator's fallback spot: screens without a nav bar (auth, start-up
 * error) get it in the same top-right corner; a `Page` shows it in its own nav bar.
 *
 * `children` float over every screen (the app's `Toast`); they know whether a `TabBar` is shown
 * (`TabBarShown`), so they stay clear of it.
 */
export function AppShell({ children }: { children?: ReactNode }) {
  const navBars = useRegistry();
  const tabBars = useRegistry();

  return (
    <NavBarRegistry value={navBars.register}>
      <TabBarRegistry value={tabBars.register}>
        <div className="flex min-h-dvh">
          <div className="min-w-0 flex-1">
            <Outlet />
          </div>
        </div>
        <OfflineCorner navBarShown={navBars.shown} />
        <TabBarShown value={tabBars.shown}>{children}</TabBarShown>
      </TabBarRegistry>
    </NavBarRegistry>
  );
}
