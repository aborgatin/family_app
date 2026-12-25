import { act, fireEvent, screen } from '@testing-library/react';
import { vi } from 'vitest';
import { capturedBy, pointerIsDown, pointerIsGone } from './pointerCapture';

/** A place on the screen, in px from its top left corner. */
export type Point = readonly [x: number, y: number];

interface FingerOptions {
  /** What touches the screen. */
  pointerType?: 'touch' | 'mouse' | 'pen';
  /** Not the first finger on the screen. */
  second?: boolean;
}

/**
 * A finger put on `target` at a point. Only what a browser sends for it: a real finger that moved
 * makes no click, so a test that wants one makes it. `cancel` is the browser taking the touch over
 * to scroll. Its events go to `target`, also once that has left the page (a browser may do so), until
 * an element captures the pointer.
 */
export function touch(
  target: Element,
  [x, y]: Point,
  { pointerType = 'touch', second = false }: FingerOptions = {},
) {
  const pointerId = second ? 3 : 2;
  const receiver = () => capturedBy(pointerId) ?? target;
  let at = { clientX: x, clientY: y };
  const event = () => ({
    ...at,
    pointerId,
    pointerType,
    isPrimary: !second,
    button: 0,
    bubbles: true,
    cancelable: true,
  });
  const finger = {
    move(...[toX, toY]: Point) {
      at = { clientX: toX, clientY: toY };
      fireEvent.pointerMove(receiver(), event());
      return finger;
    },
    /** Lets `ms` of the fake time pass, and no more: nothing else runs meanwhile. */
    wait(ms: number) {
      act(() => {
        vi.advanceTimersByTime(ms);
      });
      return finger;
    },
    lift() {
      fireEvent.pointerUp(receiver(), event());
      pointerIsGone(pointerId);
    },
    cancel() {
      fireEvent.pointerCancel(receiver(), event());
      pointerIsGone(pointerId);
    },
  };
  pointerIsDown(pointerId);
  fireEvent.pointerDown(target, event());
  return finger;
}

/** For `swipe`: a slow one far to the left. */
export const LEFT = { from: [300, 300], by: [-150, 0] } as const;

/**
 * A swipe with one finger that began on `target`, by default a slow one far to the right. Needs
 * fake `setTimeout` and `Date`.
 */
export function swipe(
  target: Element,
  { from = [100, 300], by = [150, 0], ms = 1_000 }: { from?: Point; by?: Point; ms?: number } = {},
) {
  const [x, y] = from;
  const [dx, dy] = by;
  const finger = touch(target, from);
  finger.move(x + dx / 2, y + dy / 2).wait(ms);
  finger.move(x + dx, y + dy).lift();
}

/** «Удалить» of the row that is swiped open, if there is one. */
export function revealedDelete(): HTMLElement | null {
  return screen.queryByRole('button', { name: 'Удалить' });
}

/** The circle at the left edge while a finger swipes back, and whether letting go goes back. */
export function backIndicator(): 'none' | 'grey' | 'blue' {
  const circle = document.querySelector('[data-swipe-back]');
  if (circle === null) return 'none';
  return circle.getAttribute('data-swipe-back') === 'ready' ? 'blue' : 'grey';
}
