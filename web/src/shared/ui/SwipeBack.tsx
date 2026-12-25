import { useEffect, useState } from 'react';
import { shownBackLink } from './BackLink';
import { Icon } from './Icon';
import { hasTabs, lightTab, tabBeside } from './SegmentedControl';
import {
  fillOf,
  flickTimeLeft,
  isFarEnough,
  swipeFrom,
  swipeMoved,
  type Direction,
  type SidewaysSwipe,
} from './sidewaysSwipe';
import { isRowOpen, isZoomedIn, keepsLeftSwipe, keepsTouch, pageKeepsTouches } from './swipeAreas';
import { returnTab, slideTab, turnTab } from './tabSlide';

/** The click a browser may make of a swipe comes within this time (ms) of lifting the finger. */
const CLICK_MS = 500;

interface Circle {
  /** The height of its middle (px). */
  y: number;
  /** How much of it is `accent`, 0 to 1. */
  fill: number;
  /** Letting go goes back. */
  ready: boolean;
}

interface Swipe extends SidewaysSwipe {
  /** Whether it goes back, not to a tab: settled as it sets out, whatever changes later. */
  goesBack?: boolean;
}

/**
 * Swiping back (`AppShell` has it once, for every screen): on a touch screen a swipe to the right
 * that starts anywhere presses the back button of the screen on show (`BackLink`). Meanwhile a circle
 * with «‹» at the left edge, at the height where the finger went down, fills with
 * `accent` as the finger goes, and is larger once letting go goes back. A screen without a back button has neither. On a screen with tabs (`SegmentedControl`
 * `tabs`) a swipe to either side moves one tab instead: the content follows the finger, and the tab
 * lights up once letting go turns to it; only a swipe to the right on the first one goes back.
 */
export function SwipeBack() {
  const [circle, setCircle] = useState<Circle>();

  useEffect(() => {
    let swipe: Swipe | undefined;
    let flickEnd: number | undefined;
    /** Until then a click is the end of a swipe, not a tap. */
    let clickIgnoredUntil = 0;

    /** Shows the swipe as it is now, and returns it unless it has ended. */
    function follow(next: Swipe | undefined): Swipe | undefined {
      // Also once it has begun: since then a long press may have opened a menu, or another screen,
      // one without a back button, may have opened.
      swipe = shownBackLink() === null || pageKeepsTouches() ? undefined : next;
      window.clearTimeout(flickEnd);
      if (swipe?.direction === undefined) {
        setCircle(undefined);
        lightTab(undefined);
        returnTab();
        return swipe;
      }
      swipe.goesBack ??= swipe.direction === 'right' && tabBeside('left') === undefined;
      const ready = isFarEnough(swipe);
      setCircle(swipe.goesBack ? { y: swipe.startY, fill: fillOf(swipe), ready } : undefined);
      if (!swipe.goesBack) {
        const tab = tabTowards(swipe.direction);
        lightTab(ready ? tab : undefined);
        slideTab(slideOf(swipe), tab !== undefined);
      }
      // A finger that stays where it is stops being a flick too.
      const left = flickTimeLeft(swipe);
      if (left >= 0) {
        flickEnd = window.setTimeout(() => {
          follow(swipe);
        }, left + 1);
      }
      return swipe;
    }

    function down(event: PointerEvent) {
      clickIgnoredUntil = 0;
      if (event.pointerType !== 'touch') return;
      // A second finger ends the swipe of the first, and starts none. Nor does a touch while
      // a row is open: it only closes the row.
      const starts = event.isPrimary && !keepsTouch(event.target) && !isRowOpen();
      follow(starts ? swipeFrom(event, hasTabs() && !keepsLeftSwipe(event.target)) : undefined);
    }

    function move(event: PointerEvent) {
      if (swipe?.pointerId !== event.pointerId) return;
      const hadSetOut = swipe.direction !== undefined;
      const now = follow(swipeMoved(swipe, event));
      if (hadSetOut || now?.direction === undefined) return;
      // What is under the finger may leave the page from now on (the first rows arrive), and a
      // browser may then send the finger's events to nobody: the page itself gets them.
      document.documentElement.setPointerCapture(event.pointerId);
    }

    function up(event: PointerEvent) {
      if (swipe?.pointerId !== event.pointerId) return;
      const last = follow(swipeMoved(swipe, event));
      if (last?.direction !== undefined) {
        if (isFarEnough(last)) finish(last, last.direction);
        clickIgnoredUntil = Date.now() + CLICK_MS;
      }
      follow(undefined);
    }

    function cancel(event: PointerEvent) {
      if (swipe?.pointerId === event.pointerId) follow(undefined);
    }

    /**
     * Once a swipe has set out, the page must not scroll under it: a thumb moves in an arc, and iOS
     * starts to scroll as soon as it drifts up or down, which cancels the touch (`touch-action` stops
     * only the sideways part). The pointer's own event for the same move comes first.
     */
    function keepFromScrolling(event: TouchEvent) {
      if (swipe?.direction !== undefined && event.cancelable) event.preventDefault();
    }

    function click(event: MouseEvent) {
      if (Date.now() >= clickIgnoredUntil) return;
      clickIgnoredUntil = 0;
      event.preventDefault();
      event.stopPropagation();
    }

    // On the way down (`capture`), before anything on the screen handles the touch itself.
    document.addEventListener('pointerdown', down, true);
    document.addEventListener('pointermove', move, true);
    document.addEventListener('pointerup', up, true);
    document.addEventListener('pointercancel', cancel, true);
    // Not passive, as browsers make it by default here: it prevents.
    document.addEventListener('touchmove', keepFromScrolling, { capture: true, passive: false });
    document.addEventListener('click', click, true);
    return () => {
      window.clearTimeout(flickEnd);
      document.removeEventListener('pointerdown', down, true);
      document.removeEventListener('pointermove', move, true);
      document.removeEventListener('pointerup', up, true);
      document.removeEventListener('pointercancel', cancel, true);
      document.removeEventListener('touchmove', keepFromScrolling, true);
      document.removeEventListener('click', click, true);
    };
  }, []);

  useZoomMark();

  return circle === undefined ? null : <BackIndicator {...circle} />;
}

/** The tab a swipe this way turns to: the next one comes from the right, under a finger going left. */
function tabTowards(direction: Direction): HTMLElement | undefined {
  return tabBeside(direction === 'left' ? 'right' : 'left');
}

/** How far (px) the content is from its place under this swipe: never past it the other way. */
function slideOf({ startX, x, direction }: Swipe): number {
  return direction === 'left' ? Math.min(0, x - startX) : Math.max(0, x - startX);
}

/** Lifts the finger of a swipe that went far enough: goes back, or turns to a tab, if there is one. */
function finish(swipe: Swipe, direction: Direction) {
  if (swipe.goesBack) {
    press(shownBackLink());
    return;
  }
  const tab = tabTowards(direction);
  if (tab === undefined) return;
  turnTab(direction, () => {
    press(tab);
  });
}

/** `<html data-zoomed-in>` while the page is zoomed in: a finger moves it sideways too (theme.css). */
function useZoomMark() {
  useEffect(() => {
    const viewport = window.visualViewport;
    function mark() {
      document.documentElement.toggleAttribute('data-zoomed-in', isZoomedIn());
    }
    mark();
    viewport?.addEventListener('resize', mark);
    return () => {
      viewport?.removeEventListener('resize', mark);
      document.documentElement.removeAttribute('data-zoomed-in');
    };
  }, []);
}

/**
 * Presses the back button or a tab, if there is one to press. The field being edited loses the focus
 * first, so that it saves itself.
 */
function press(control: HTMLElement | null | undefined) {
  if (!control) return;
  if (document.activeElement instanceof HTMLElement) document.activeElement.blur();
  control.click();
}

/** The circle of a swipe back: over the screen, which doesn't move. */
function BackIndicator({ y, fill, ready }: Circle) {
  const layer = 'flex size-11 items-center justify-center';
  return (
    <div
      aria-hidden="true"
      data-swipe-back={ready ? 'ready' : 'waiting'}
      className={
        'pointer-events-none fixed left-[max(0.5rem,env(safe-area-inset-left))] z-30 size-11 ' +
        '-translate-y-1/2 overflow-hidden rounded-full bg-fill text-secondary-label shadow-lg ' +
        `transition-transform duration-150 ${ready ? 'scale-125' : ''}`
      }
      style={{ top: y }}
    >
      <div className={layer}>
        <Icon name="back" />
      </div>
      <div
        data-swipe-fill=""
        className="absolute inset-y-0 left-0 overflow-hidden bg-accent text-on-accent"
        style={{ width: `${String(fill * 100)}%` }}
      >
        <div className={layer}>
          <Icon name="back" />
        </div>
      </div>
    </div>
  );
}
