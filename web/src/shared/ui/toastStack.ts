import { createContext } from 'react';

/**
 * Where `AppShell` wants every `Toast` shown: one element at the bottom of the window, so that two
 * at once stand one above the other, whichever screen placed them. `null` until it is there.
 */
export const ToastStack = createContext<HTMLElement | null>(null);
