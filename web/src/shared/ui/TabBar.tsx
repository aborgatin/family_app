import { createContext, useContext, useLayoutEffect } from 'react';
import { NavLink } from 'react-router';
import { Icon, type IconName } from './Icon';

/** Counts the mounted tab bars, so `AppShell` knows whether one is shown (`TabBarShown`). */
export const TabBarRegistry = createContext<(() => () => void) | null>(null);

/** Whether a tab bar is shown at the bottom of the window: a `Toast` then floats above it. */
export const TabBarShown = createContext(false);

/** One tab: the screen it opens, its already translated label and its icon. */
export interface Tab {
  to: string;
  label: string;
  icon: IconName;
}

interface TabBarProps {
  /** Already translated; names the bar for screen readers. */
  label: string;
  tabs: readonly Tab[];
}

/**
 * The iOS tab bar, fixed at the bottom of the window over `bar` with a top hairline: each tab an
 * icon over a `caption` label, `accent` for the current one (`aria-current="page"`, the tab whose
 * path is the location's), `secondary-label` for the others. It pads by the bottom safe-area
 * inset; on a wide window the tabs sit in the 640px column. Given to a `Page` as `tabBar`, which
 * leaves room for it under the content; while it is shown, a `Toast` floats above it.
 */
export function TabBar({ label, tabs }: TabBarProps) {
  const register = useContext(TabBarRegistry);
  useLayoutEffect(() => register?.(), [register]);
  return (
    <nav
      aria-label={label}
      className="fixed inset-x-0 bottom-0 z-10 border-t border-separator bg-bar pb-safe-0 backdrop-blur-xl"
    >
      <ul className="mx-auto flex max-w-160 px-safe-2">
        {tabs.map((tab) => (
          <li key={tab.to} className="flex flex-1 justify-center">
            <NavLink
              to={tab.to}
              end
              className={({ isActive }) =>
                'flex min-h-12 min-w-16 cursor-pointer flex-col items-center justify-center ' +
                'gap-0.5 rounded-md px-3 pt-1.5 pb-1 text-caption font-medium no-underline ' +
                'select-none focus-visible:outline-2 focus-visible:-outline-offset-2 ' +
                'focus-visible:outline-accent ' +
                (isActive ? 'text-accent' : 'text-secondary-label hover:text-label')
              }
            >
              <Icon name={tab.icon} size={24} />
              <span>{tab.label}</span>
            </NavLink>
          </li>
        ))}
      </ul>
    </nav>
  );
}
