import { type ComponentProps, createContext, type ReactNode, useCallback, useContext } from 'react';
import { Link, type NavigateOptions, type To, useNavigate } from 'react-router';
import type { PageBack } from './Page';

interface Scope {
  state: unknown;
  /** Whether a path is one of the scope's screens, the only ones its `state` goes to. */
  covers: (path: string) => boolean;
}

const ScopeState = createContext<Scope | undefined>(undefined);

/**
 * Gives every in-app link inside it, and `useScopedNavigate`, the history `state` `state` unless
 * the link sets its own, when the link goes to a path the scope `covers`: for screens that pass on
 * where they were opened from (a List's screens, opened from Home), so a new link among them can't
 * forget it, and a link leaving them (back to Home) takes nothing along.
 */
export function LinkStateScope({ state, covers, children }: Scope & { children: ReactNode }) {
  return <ScopeState value={{ state, covers }}>{children}</ScopeState>;
}

/** The scope's `state` for a link to `to`, unless the link gives its own. */
function stateFor(scope: Scope | undefined, to: To, own: unknown): unknown {
  if (own !== undefined || scope === undefined) return own;
  const path = typeof to === 'string' ? to : to.pathname;
  return path !== undefined && scope.covers(path) ? scope.state : undefined;
}

/** React Router's `Link`, its `state` the `LinkStateScope`'s unless given: every link of the kit. */
export function RouterLink({ state, ...props }: ComponentProps<typeof Link>) {
  const scope = useContext(ScopeState);
  return <Link state={stateFor(scope, props.to, state)} {...props} />;
}

/** `useNavigate()`, its `state` the `LinkStateScope`'s unless given. */
export function useScopedNavigate(): (
  to: string,
  options?: NavigateOptions,
) => void | Promise<void> {
  const navigate = useNavigate();
  const scope = useContext(ScopeState);
  return useCallback(
    (to, options = {}) => navigate(to, { ...options, state: stateFor(scope, to, options.state) }),
    [navigate, scope],
  );
}

/**
 * The history state of a link to a screen that goes back to `back`, the screen it was opened from,
 * when that isn't its usual back: a Document opened from an event's paperclip, a Child's settings
 * from the Child page. The opened screen reads it with `openedFromBack`.
 */
export function openedFrom(back: PageBack): { openedFrom: PageBack } {
  return { openedFrom: back };
}

/** The screen this one was opened from, if its history state names one (`openedFrom`). */
export function openedFromBack(state: unknown): PageBack | undefined {
  if (typeof state !== 'object' || state === null || !('openedFrom' in state)) return undefined;
  const back: unknown = state.openedFrom;
  return typeof back === 'object' &&
    back !== null &&
    'to' in back &&
    typeof back.to === 'string' &&
    'title' in back &&
    typeof back.title === 'string'
    ? { to: back.to, title: back.title }
    : undefined;
}
