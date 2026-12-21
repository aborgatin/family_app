import { createContext } from 'react';
import { NavLink } from 'react-router';
import { Icon, type IconName } from './Icon';
import { createMountRegistry, useRegisterMounted } from './mountRegistry';

/** Counts the mounted tab bars, so `AppShell` knows whether one is shown (`TabBarShown`). */
export const TabBarRegistry = createMountRegistry();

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
 * path is the location's), `secondary-label` for the others. Its row is `--tab-bar-height` tall
 * (theme.css), padded by the bottom safe-area inset; on a wide window the tabs sit in the 640px
 * column. Given to a `Page` as `tabBar`, which leaves room for it under the content
 * (`pb-tab-bar-12`); while it is shown, a `Toast` floats above it (`pb-tab-bar-5`).
 */
export function TabBar({ label, tabs }: TabBarProps) {
  useRegisterMounted(TabBarRegistry);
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
                'flex min-h-(--tab-bar-height) min-w-16 cursor-pointer flex-col items-center ' +
                'justify-center gap-0.5 rounded-md px-3 pt-1.5 pb-1 text-caption font-medium ' +
                'no-underline select-none focus-visible:outline-2 focus-visible:-outline-offset-2 ' +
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
