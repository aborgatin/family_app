import { useEffect, useState } from 'react';
import { shownBackLink } from './BackLink';
import { Icon } from './Icon';
import { hasTabs, tabBeside } from './SegmentedControl';
import {
  flickTimeLeft,
  isFarEnough,
  swipeFrom,
  swipeMoved,
  type SidewaysSwipe,
} from './sidewaysSwipe';
import { isRowOpen, isZoomedIn, keepsLeftSwipe, keepsTouch, pageKeepsTouches } from './swipeAreas';

/** The click a browser may make of a swipe comes within this time (ms) of lifting the finger. */
const CLICK_MS = 500;

interface Swipe extends SidewaysSwipe {
  /** Whether it goes back, not to a tab: settled as it sets out, whatever changes later. */
  goesBack?: boolean;
}

/**
 * Swiping back (`AppShell` has it once, for every screen): on a touch screen a swipe to the right
 * that starts anywhere presses the back button of the screen on show (`BackLink`). Meanwhile a circle
 * with «‹» at the left edge, at the finger's height, is grey, and `accent` once letting go goes
 * back. A screen without a back button has neither. On a screen with tabs (`SegmentedControl`
 * `tabs`) a swipe to either side moves one tab instead, with no circle; only a swipe to the right on
 * the first one goes back.
 */
export function SwipeBack() {
  const [circle, setCircle] = useState<{ y: number; ready: boolean }>();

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
        return swipe;
      }
      swipe.goesBack ??= swipe.direction === 'right' && tabBeside('left') === undefined;
      setCircle(swipe.goesBack ? { y: swipe.y, ready: isFarEnough(swipe) } : undefined);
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
        if (isFarEnough(last)) {
          press(
            last.goesBack
              ? shownBackLink()
              : tabBeside(last.direction === 'left' ? 'right' : 'left'),
          );
        }
        clickIgnoredUntil = Date.now() + CLICK_MS;
      }
      follow(undefined);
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
