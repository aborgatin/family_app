/** What makes a touch a swipe (docs/design.md "SwipeBack"), in px and ms. */
const SWIPE = {
  /** A touch this near the left edge is the system's own back gesture. */
  edge: 24,
  /** How far a finger goes before its direction is decided, until it is lifted. */
  direction: 10,
  /** At least so many times as far sideways as up or down. */
  slope: 2,
  /** Far enough, however slowly. */
  far: 80,
  /** Far enough for a flick, a swipe that takes no longer than `flickMs`. */
  flick: 40,
  flickMs: 300,
} as const;

export type Direction = 'left' | 'right';

/** A finger on the screen that may be swiping sideways. */
export interface SidewaysSwipe {
  pointerId: number;
  startX: number;
  startY: number;
  startedAt: number;
  x: number;
  y: number;
  /** Whether a swipe to the left does anything where it began; if not, it is no swipe. */
  allowsLeft: boolean;
  /** Where it set out: from then on it is a swipe that way, until it is lifted. */
  direction: Direction | undefined;
}

/** The swipe a touch may become, or `undefined` for one at the left edge. */
export function swipeFrom(event: PointerEvent, allowsLeft: boolean): SidewaysSwipe | undefined {
  const { pointerId, clientX: x, clientY: y } = event;
  if (x < SWIPE.edge) return undefined;
  return {
    pointerId,
    startX: x,
    startY: y,
    startedAt: Date.now(),
    x,
    y,
    allowsLeft,
    direction: undefined,
  };
}

/** The swipe with its finger where it is now, or `undefined` once it set out another way. */
export function swipeMoved<S extends SidewaysSwipe>(swipe: S, event: PointerEvent): S | undefined {
  const moved = { ...swipe, x: event.clientX, y: event.clientY };
  if (moved.direction !== undefined) return moved;
  if (!hasSetOut(moved.x - moved.startX, moved.y - moved.startY)) return moved;
  if (distance(moved, 'right') > 0) return { ...moved, direction: 'right' };
  if (moved.allowsLeft && distance(moved, 'left') > 0) return { ...moved, direction: 'left' };
  return undefined;
}

/**
 * Whether a finger that moved this far (px) has set out, and its direction is decided; until then it
 * is still held in one place. A row with «Удалить» and a long press ask too, so that they and
 * `SwipeBack` never both take the same touch.
 */
export function hasSetOut(dx: number, dy: number): boolean {
  return Math.hypot(dx, dy) >= SWIPE.direction;
}

/** Whether lifting the finger now goes back, or to another tab, or closes an open row. */
export function isFarEnough(swipe: SidewaysSwipe): boolean {
  if (swipe.direction === undefined) return false;
  const gone = distance(swipe, swipe.direction);
  return gone >= SWIPE.far || (gone >= SWIPE.flick && flickTimeLeft(swipe) >= 0);
}

/** How long (ms) the swipe can still end as a flick; negative once it is too slow for one. */
export function flickTimeLeft(swipe: SidewaysSwipe): number {
  return SWIPE.flickMs - (Date.now() - swipe.startedAt);
}

/** How far (px) the finger is in this direction; 0 the other way, or not nearly horizontal. */
function distance({ startX, startY, x, y }: SidewaysSwipe, direction: Direction): number {
  const gone = direction === 'right' ? x - startX : startX - x;
  return gone >= SWIPE.slope * Math.abs(y - startY) ? Math.max(0, gone) : 0;
}
