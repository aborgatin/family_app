import { useEffect, useRef, type MouseEvent, type PointerEvent } from 'react';

/** How long a finger is held (ms). */
const HOLD = 500;
/** A finger that moved less than this (px) is still held in one place. */
const SLOP = 10;

interface Press {
  pointerId: number;
  x: number;
  y: number;
  timer: number;
}

/**
 * The handlers of an element that a finger (or pen) can be held on: `onHold` runs after half a
 * second in one place, with the element and where the finger is. Moving the finger, a second one,
 * lifting it or the browser taking the touch over to scroll cancels it. Until then the browser's
 * own long press (Chrome on Android sends a `contextmenu`) is kept away.
 */
export function useLongPress(onHold: (element: HTMLElement, x: number) => void) {
  const press = useRef<Press | null>(null);

  function cancel() {
    if (press.current === null) return;
    window.clearTimeout(press.current.timer);
    press.current = null;
  }
  useEffect(
    () => () => {
      window.clearTimeout(press.current?.timer);
    },
    [],
  );

  return {
    onPointerDown: (event: PointerEvent<HTMLElement>) => {
      cancel();
      // `isPrimary`: not a second finger; `button`: not a pen's right-click.
      if (event.pointerType === 'mouse' || !event.isPrimary || event.button !== 0) return;
      const element = event.currentTarget;
      const { pointerId, clientX: x, clientY: y } = event;
      const timer = window.setTimeout(() => {
        press.current = null;
        onHold(element, x);
      }, HOLD);
      press.current = { pointerId, x, y, timer };
    },
    onPointerMove: (event: PointerEvent<HTMLElement>) => {
      const held = press.current;
      if (held?.pointerId !== event.pointerId) return;
      if (Math.hypot(event.clientX - held.x, event.clientY - held.y) >= SLOP) cancel();
    },
    onPointerUp: cancel,
    onPointerCancel: cancel,
    onContextMenu: (event: MouseEvent<HTMLElement>) => {
      if (press.current !== null) event.preventDefault();
    },
  };
}
