import { useEffect, useState } from 'react';
import { shownBackLink } from './BackLink';
import { Icon } from './Icon';
import {
  flickTimeLeft,
  isFarEnough,
  swipeFrom,
  swipeMoved,
  type SidewaysSwipe,
} from './sidewaysSwipe';
import { isRowOpen, isZoomedIn, keepsTouch, pageKeepsTouches } from './swipeAreas';

/** The click a browser may make of a swipe comes within this time (ms) of lifting the finger. */
const CLICK_MS = 500;

/**
 * Swiping back (`AppShell` has it once, for every screen): on a touch screen a swipe to the right
 * that starts anywhere presses the back button of the screen on show (`BackLink`). Meanwhile a circle
 * with «‹» at the left edge, at the finger's height, is grey, and `accent` once letting go goes
 * back. A screen without a back button has neither.
 */
export function SwipeBack() {
  const [circle, setCircle] = useState<{ y: number; ready: boolean }>();

  useEffect(() => {
    let swipe: SidewaysSwipe | undefined;
    let flickEnd: number | undefined;
    /** Until then a click is the end of a swipe, not a tap. */
    let clickIgnoredUntil = 0;

    /** Shows the swipe as it is now, and returns it unless it has ended. */
    function follow(next: SidewaysSwipe | undefined): SidewaysSwipe | undefined {
      // Also once it has begun: since then a long press may have opened a menu, or another screen,
      // one without a back button, may have opened.
      swipe = shownBackLink() === null || pageKeepsTouches() ? undefined : next;
      window.clearTimeout(flickEnd);
      if (swipe?.recognised !== true) {
        setCircle(undefined);
        return swipe;
      }
      setCircle({ y: swipe.y, ready: isFarEnough(swipe) });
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
      follow(starts ? swipeFrom(event) : undefined);
    }

    function move(event: PointerEvent) {
      if (swipe?.pointerId === event.pointerId) follow(swipeMoved(swipe, event));
    }

    function up(event: PointerEvent) {
      if (swipe?.pointerId !== event.pointerId) return;
      const last = follow(swipeMoved(swipe, event));
      follow(undefined);
      if (last?.recognised !== true) return;
      if (isFarEnough(last)) goBack();
      clickIgnoredUntil = Date.now() + CLICK_MS;
    }

    function cancel(event: PointerEvent) {
      if (swipe?.pointerId === event.pointerId) follow(undefined);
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
    document.addEventListener('click', click, true);
    return () => {
      window.clearTimeout(flickEnd);
      document.removeEventListener('pointerdown', down, true);
      document.removeEventListener('pointermove', move, true);
      document.removeEventListener('pointerup', up, true);
      document.removeEventListener('pointercancel', cancel, true);
      document.removeEventListener('click', click, true);
    };
  }, []);

  useZoomMark();

  return circle === undefined ? null : <BackIndicator {...circle} />;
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

/** Presses the back button. The field being edited loses the focus first, so that it saves itself. */
function goBack() {
  if (document.activeElement instanceof HTMLElement) document.activeElement.blur();
  shownBackLink()?.click();
}

/** The circle of a swipe back: over the screen, which doesn't move. */
function BackIndicator({ y, ready }: { y: number; ready: boolean }) {
  return (
    <div
      aria-hidden="true"
      data-swipe-back={ready ? 'ready' : 'waiting'}
      className={
        'pointer-events-none fixed left-[max(0.5rem,env(safe-area-inset-left))] z-30 flex size-11 ' +
        '-translate-y-1/2 items-center justify-center rounded-full shadow-lg transition-colors ' +
        'duration-150 ' +
        (ready ? 'bg-accent text-on-accent' : 'bg-fill text-secondary-label')
      }
      style={{ top: y }}
    >
      <Icon name="back" />
    </div>
  );
}
