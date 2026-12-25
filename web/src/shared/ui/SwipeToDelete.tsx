import {
  useEffect,
  useRef,
  useState,
  type HTMLAttributes,
  type MouseEvent,
  type PointerEvent,
  type ReactNode,
  type Ref,
} from 'react';
import { hasSetOut, isFarEnough, swipeFrom, swipeMoved, type SidewaysSwipe } from './sidewaysSwipe';
import { OWN_LEFT_SWIPES, ROW_OPEN } from './swipeAreas';

/** How far the row slides to reveal «Удалить» (px); a longer swipe stops there. */
const REVEAL = 88;

interface Drag {
  pointerId: number;
  x: number;
  y: number;
  /** The offset when the finger went down. */
  from: number;
  /** It set out sideways, to where the row can move: from then on the row follows it. */
  taken: boolean;
  /** The same finger as a swipe to the right, while it may be one: that closes an open row. */
  right: SidewaysSwipe | undefined;
}

type SwipeToDeleteProps = Omit<HTMLAttributes<HTMLDivElement>, 'children'> & {
  /** Already translated, «Удалить». */
  label: string;
  /** Runs on «Удалить» (which should ask first). */
  onDelete: () => void;
  /** Off: the row doesn't move (e.g. in edit mode). */
  disabled?: boolean;
  children: ReactNode;
  ref?: Ref<HTMLDivElement>;
};

/**
 * Swipe a row left on a touch screen to reveal a red «Удалить» behind it, as on iOS. A full swipe
 * only reveals it: deleting is always a separate tap, which then asks. A swipe right anywhere, a tap
 * on the row or a tap anywhere else closes it. On a closed row a swipe right goes back, or to the
 * tab before (`SwipeBack`). Touch only: mouse and pen do nothing (the Mac uses right-click,
 * keyboards use edit mode). Fills its row; the row's content goes inside.
 */
export function SwipeToDelete({
  label,
  onDelete,
  disabled = false,
  children,
  ref,
  ...rest
}: SwipeToDeleteProps) {
  const [offset, setOffset] = useState(0);
  const [dragging, setDragging] = useState(false);
  const drag = useRef<Drag | null>(null);
  /** What the last swipe started on, the row's content or «Удалить»: a click there may be its end. */
  const swipeStartedOn = useRef<EventTarget | null>(null);
  const root = useRef<HTMLDivElement | null>(null);
  // Turning it off (edit mode) closes it.
  const [wasDisabled, setWasDisabled] = useState(disabled);
  if (disabled !== wasDisabled) {
    setWasDisabled(disabled);
    if (disabled) setOffset(0);
  }
  const open = offset < 0;

  // While open, a tap anywhere outside the row closes it.
  useEffect(() => {
    if (!open || dragging) return;
    function outside(event: globalThis.PointerEvent) {
      if (!(event.target instanceof Node) || root.current?.contains(event.target) !== true) {
        setOffset(0);
      }
    }
    document.addEventListener('pointerdown', outside);
    return () => {
      document.removeEventListener('pointerdown', outside);
    };
  }, [open, dragging]);

  function down(event: PointerEvent<HTMLElement>) {
    // Not a second finger either: the row stays with the first.
    if (disabled || event.pointerType !== 'touch' || !event.isPrimary) return;
    drag.current = {
      pointerId: event.pointerId,
      x: event.clientX,
      y: event.clientY,
      from: offset,
      taken: false,
      right: swipeFrom(event.nativeEvent, false),
    };
    swipeStartedOn.current = null;
  }

  function move(event: PointerEvent<HTMLElement>) {
    const current = drag.current;
    if (current?.pointerId !== event.pointerId) return;
    current.right &&= swipeMoved(current.right, event.nativeEvent);
    const dx = event.clientX - current.x;
    const dy = event.clientY - current.y;
    if (!current.taken) {
      if (!hasSetOut(dx, dy)) return;
      // Up and down is scrolling; to the right a closed row can't move: that swipe is `SwipeBack`'s.
      if (Math.abs(dx) <= Math.abs(dy) || (dx > 0 && current.from === 0)) {
        drag.current = null;
        return;
      }
      current.taken = true;
      event.currentTarget.setPointerCapture(event.pointerId);
      setDragging(true);
    }
    swipeStartedOn.current = event.currentTarget;
    setOffset(Math.min(0, Math.max(-REVEAL, current.from + dx)));
  }

  function up(event: PointerEvent<HTMLElement>) {
    const right = drag.current?.right;
    // A quick flick to the right closes the row however short of half way it ends.
    if (settle(event) && right !== undefined && isFarEnough(right)) setOffset(0);
  }

  /** Ends the drag of this finger, if it has one: the row goes to where it is nearest. */
  function settle(event: PointerEvent<HTMLElement>): boolean {
    if (drag.current?.pointerId !== event.pointerId) return false;
    drag.current = null;
    setDragging(false);
    setOffset((now) => (now < -REVEAL / 2 ? -REVEAL : 0));
    return true;
  }

  /** Whether this click is the end of the last swipe, not a tap; only the first one is. */
  function endsSwipe(event: MouseEvent<HTMLElement>): boolean {
    if (swipeStartedOn.current !== event.currentTarget) return false;
    swipeStartedOn.current = null;
    return true;
  }

  /** On the row's content and on «Удалить»: a swipe may start on either. */
  const swipeHandlers = {
    onPointerDown: down,
    onPointerMove: move,
    onPointerUp: up,
    onPointerCancel: settle,
  };

  return (
    <div
      {...rest}
      {...(!disabled && OWN_LEFT_SWIPES)}
      {...(open && ROW_OPEN)}
      ref={(element) => {
        root.current = element;
        if (typeof ref === 'function') ref(element);
        else if (ref) ref.current = element;
      }}
      className="relative flex flex-1 self-stretch overflow-hidden"
    >
      {/* Also while a swipe that started on it has closed the row: it keeps the finger. */}
      {(open || dragging) && (
        <button
          type="button"
          {...swipeHandlers}
          onClick={(event) => {
            // The click that ends a swipe deletes nothing.
            if (endsSwipe(event)) return;
            setOffset(0);
            onDelete();
          }}
          className={
            'absolute inset-y-0 right-0 flex cursor-pointer items-center justify-center ' +
            'bg-destructive-fill px-2 text-body text-on-accent focus-visible:outline-2 ' +
            'focus-visible:-outline-offset-4 focus-visible:outline-on-accent'
          }
          style={{ width: REVEAL }}
        >
          {label}
        </button>
      )}
      <div
        {...swipeHandlers}
        onClickCapture={(event) => {
          // The click that ends a swipe, or a tap while open, only closes the row.
          if (endsSwipe(event) || (open && !dragging)) {
            event.preventDefault();
            event.stopPropagation();
            setOffset(0);
          }
        }}
        className={
          'relative flex min-w-0 flex-1 touch-pan-y bg-cell ' +
          (dragging ? '' : 'transition-transform duration-200 ease-out')
        }
        style={{ transform: offset === 0 ? undefined : `translateX(${String(offset)}px)` }}
      >
        {children}
      </div>
    </div>
  );
}
