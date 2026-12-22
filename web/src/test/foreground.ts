import { act } from '@testing-library/react';

/** The app comes back to the foreground (e.g. switching back to it on the phone). */
export function bringToForeground(): void {
  // jsdom says `prerender`.
  Object.defineProperty(document, 'visibilityState', { value: 'visible', configurable: true });
  act(() => {
    document.dispatchEvent(new Event('visibilitychange'));
  });
}
