import { useState, type ReactNode } from 'react';
import { Outlet } from 'react-router';
import { NavBarRegistry, OfflineCorner } from './OfflineIndicator';
import { useMountCount } from './mountRegistry';
import { SwipeBack } from './SwipeBack';
import { SwipeDebugPanel } from './SwipeDebugPanel';
import { ToastStack } from './toastStack';

/**
 * The frame every screen renders in (a layout route in `app/routes.tsx`). Today it holds one
 * content pane as wide as the window, and each `Page` centres its own column in it.
 *
 * It also owns the offline indicator's fallback spot: screens without a nav bar (auth, start-up
 * error) get it in the same top-right corner; a `Page` shows it in its own nav bar.
 *
 * `children` float over every screen (the app's `Toast`). Every `Toast`, a screen's too, shows in
 * one stack at the bottom of the window, a later one above the earlier, which stays in its place.
 */
export function AppShell({ children }: { children?: ReactNode }) {
  const navBars = useMountCount();
  const [toasts, setToasts] = useState<HTMLElement | null>(null);

  return (
    <NavBarRegistry value={navBars.register}>
      <ToastStack value={toasts}>
        <div className="flex min-h-dvh">
          <div className="min-w-0 flex-1 overflow-x-clip">
            <Outlet />
          </div>
        </div>
        <SwipeBack />
        <SwipeDebugPanel />
        <OfflineCorner navBarShown={navBars.shown} />
        {children}
      </ToastStack>
      <div
        ref={setToasts}
        className={
          'pointer-events-none fixed inset-x-0 bottom-0 z-20 flex flex-col-reverse gap-2 ' +
          'px-safe-4 pb-safe-4'
        }
      />
    </NavBarRegistry>
  );
}
