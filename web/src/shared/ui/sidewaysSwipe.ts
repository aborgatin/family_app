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

/** A finger on the screen that may be swiping to the right. */
export interface SidewaysSwipe {
  pointerId: number;
  startX: number;
  startY: number;
  startedAt: number;
  x: number;
  y: number;
  /** It set out to the right: from then on it is a swipe, until it is lifted. */
  recognised: boolean;
}

/** The swipe a touch may become, or `undefined` for one at the left edge. */
export function swipeFrom(event: PointerEvent): SidewaysSwipe | undefined {
  const { pointerId, clientX: x, clientY: y } = event;
  if (x < SWIPE.edge) return undefined;
  return { pointerId, startX: x, startY: y, startedAt: Date.now(), x, y, recognised: false };
}

/** The swipe with its finger where it is now, or `undefined` once it set out another way. */
export function swipeMoved(swipe: SidewaysSwipe, event: PointerEvent): SidewaysSwipe | undefined {
  const moved = { ...swipe, x: event.clientX, y: event.clientY };
  if (moved.recognised) return moved;
  if (!hasSetOut(moved.x - moved.startX, moved.y - moved.startY)) return moved;
  return goesRight(moved) ? { ...moved, recognised: true } : undefined;
}

/**
 * Whether a finger that moved this far (px) has set out, and its direction is decided. A row with
 * «Удалить» asks too, so that it and `SwipeBack` never both take the same touch.
 */
export function hasSetOut(dx: number, dy: number): boolean {
  return Math.hypot(dx, dy) >= SWIPE.direction;
}

/** Whether lifting the finger now goes back. */
export function isFarEnough(swipe: SidewaysSwipe): boolean {
  if (!swipe.recognised || !goesRight(swipe)) return false;
  const distance = swipe.x - swipe.startX;
  return distance >= SWIPE.far || (distance >= SWIPE.flick && flickTimeLeft(swipe) >= 0);
}

/** How long (ms) the swipe can still end as a flick; negative once it is too slow for one. */
export function flickTimeLeft(swipe: SidewaysSwipe): number {
  return SWIPE.flickMs - (Date.now() - swipe.startedAt);
}

function goesRight({ startX, startY, x, y }: SidewaysSwipe): boolean {
  return x > startX && x - startX >= SWIPE.slope * Math.abs(y - startY);
}
