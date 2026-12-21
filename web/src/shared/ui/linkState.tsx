import { type ComponentProps, createContext, type ReactNode, useCallback, useContext } from 'react';
import { Link, type NavigateOptions, useNavigate } from 'react-router';

const ScopeState = createContext<unknown>(undefined);

/**
 * Gives every in-app link inside it, and `useScopedNavigate`, the history `state` `state` unless
 * the link sets its own: for screens that pass on where they were opened from (a List's screens,
 * opened from Home), so a new link among them can't forget it.
 */
export function LinkStateScope({ state, children }: { state: unknown; children: ReactNode }) {
  return <ScopeState value={state}>{children}</ScopeState>;
}

/** React Router's `Link`, its `state` the `LinkStateScope`'s unless given: every link of the kit. */
export function RouterLink({ state, ...props }: ComponentProps<typeof Link>) {
  const own: unknown = state;
  const scoped = useContext(ScopeState);
  return <Link state={own ?? scoped} {...props} />;
}

/** `useNavigate()`, its `state` the `LinkStateScope`'s unless given. */
export function useScopedNavigate(): (
  to: string,
  options?: NavigateOptions,
) => void | Promise<void> {
  const navigate = useNavigate();
  const scoped = useContext(ScopeState);
  return useCallback(
    (to, options = {}) => {
      const own: unknown = options.state;
      return navigate(to, { ...options, state: own ?? scoped });
    },
    [navigate, scoped],
  );
}
