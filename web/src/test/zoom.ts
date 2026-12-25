import { act } from '@testing-library/react';
import { vi } from 'vitest';

/**
 * The page zoomed in by `scale` with two fingers (1: not zoomed), which jsdom can't do; `zoomTo`
 * changes it, telling the app. The test file undoes it: `afterEach` with `vi.unstubAllGlobals()`.
 */
export function zoomPage(scale: number) {
  const viewport = Object.assign(new EventTarget(), { scale });
  vi.stubGlobal('visualViewport', viewport);
  return {
    zoomTo(next: number) {
      act(() => {
        viewport.scale = next;
        viewport.dispatchEvent(new Event('resize'));
      });
    },
  };
}
