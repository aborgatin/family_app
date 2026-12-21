import { createContext, useCallback, useContext, useLayoutEffect, useState } from 'react';

/** Adds one mounted thing to a count and returns the call that takes it away again. */
type Register = () => () => void;

/**
 * A context through which `AppShell` counts what is mounted somewhere below it (nav bars, tab
 * bars), so it knows whether one is shown.
 */
export function createMountRegistry() {
  return createContext<Register | null>(null);
}

/** `AppShell`'s side: whether anything is registered, and the `register` the context gives. */
export function useMountCount(): { shown: boolean; register: Register } {
  const [count, setCount] = useState(0);
  const register = useCallback(() => {
    setCount((value) => value + 1);
    return () => {
      setCount((value) => value - 1);
    };
  }, []);
  return { shown: count > 0, register };
}

/** The mounted thing's side: counted in `registry` while the calling component is mounted. */
export function useRegisterMounted(registry: ReturnType<typeof createMountRegistry>) {
  const register = useContext(registry);
  useLayoutEffect(() => register?.(), [register]);
}
