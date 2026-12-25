/** What makes a touch a swipe (docs/design.md "SwipeBack"), in px and ms. */
const SWIPE = {
  /** A touch this near the left edge is the system's own back gesture. */
  edge: 24,
  /** How far a finger goes before its direction is decided, until it is lifted. */
  direction: 10,
  /** To set out: at least so many times as far sideways as up or down. */
  slope: 2,
  /** Far enough, however slowly; and as far back again from the furthest point calls it off. */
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
  /** It has gone far enough, and not come back as far since. */
  far: boolean;
  /** It went far enough once and came back: no flick any more. */
  calledOff: boolean;
  /** Where (px, in its direction) it last turned: the furthest while `far`, else the nearest. */
  turn: number;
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
    far: false,
    calledOff: false,
    turn: 0,
  };
}

/** The swipe with its finger where it is now, or `undefined` once it set out another way. */
export function swipeMoved<S extends SidewaysSwipe>(swipe: S, event: PointerEvent): S | undefined {
  const moved = { ...swipe, x: event.clientX, y: event.clientY };
  if (moved.direction !== undefined) return measured(moved);
  if (!hasSetOut(moved.x - moved.startX, moved.y - moved.startY)) return moved;
  if (isSteep(moved)) return undefined;
  if (moved.x > moved.startX) return measured({ ...moved, direction: 'right' });
  return moved.allowsLeft ? measured({ ...moved, direction: 'left' }) : undefined;
}

/** Whether the finger went too much up or down to set out sideways. */
export function isSteep({ startX, startY, x, y }: SidewaysSwipe): boolean {
  return Math.abs(x - startX) < SWIPE.slope * Math.abs(y - startY);
}

/** `swipe` with `far` as its finger makes it now. */
function measured<S extends SidewaysSwipe>(swipe: S): S {
  const gone = distance(swipe);
  if (swipe.far) {
    const turn = Math.max(swipe.turn, gone);
    return turn - gone >= SWIPE.far
      ? { ...swipe, far: false, calledOff: true, turn: gone }
      : { ...swipe, turn };
  }
  const turn = Math.min(swipe.turn, gone);
  return gone - turn >= SWIPE.far ? { ...swipe, far: true, turn: gone } : { ...swipe, turn };
}

/** How far (px) the finger still has to go, on or back, until `far` changes. */
export function untilTurn(swipe: SidewaysSwipe): number {
  return SWIPE.far - Math.abs(distance(swipe) - swipe.turn);
}

/**
 * Whether a finger that moved this far (px) has set out, and its direction is decided; until then it
 * is still held in one place. A row with «Удалить» and a long press ask too, so that they and
 * `SwipeBack` never both take the same touch.
 */
export function hasSetOut(dx: number, dy: number): boolean {
  return Math.hypot(dx, dy) >= SWIPE.direction;
}

/**
 * How full the circle is, 0 to 1: it fills on the way to `far`, and empties on the way back to being
 * called off.
 */
export function fillOf(swipe: SidewaysSwipe): number {
  const left = untilTurn(swipe) / SWIPE.far;
  return swipe.far ? left : 1 - left;
}

/** Whether lifting the finger now goes back, or to another tab. */
export function isFarEnough(swipe: SidewaysSwipe): boolean {
  return swipe.far || isFlick(swipe);
}

/** Whether lifting the finger now ends a quick flick; one to the right closes an open row too. */
export function isFlick(swipe: SidewaysSwipe): boolean {
  if (swipe.direction === undefined || swipe.calledOff) return false;
  return distance(swipe) >= SWIPE.flick && flickTimeLeft(swipe) >= 0;
}

/** How long (ms) the swipe can still end as a flick; negative once it is too slow for one. */
export function flickTimeLeft(swipe: SidewaysSwipe): number {
  return SWIPE.flickMs - (Date.now() - swipe.startedAt);
}

/**
 * How far (px) the finger is in the direction it set out; 0 the other way. Up and down no longer
 * counts: a thumb moves in an arc.
 */
function distance({ startX, x, direction }: SidewaysSwipe): number {
  return Math.max(0, direction === 'left' ? startX - x : x - startX);
}
