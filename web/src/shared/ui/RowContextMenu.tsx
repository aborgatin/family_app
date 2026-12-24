import * as ContextMenu from '@radix-ui/react-context-menu';
import {
  useRef,
  useState,
  useSyncExternalStore,
  type KeyboardEvent,
  type MouseEvent,
  type ReactNode,
} from 'react';
import { useScopedNavigate } from './linkState';
import { MENU, menuItemClasses } from './menuStyles';
import type { NavMenuItem } from './NavMenu';
import { useLongPress } from './useLongPress';

const FINE_POINTER = '(pointer: fine)';

function subscribe(changed: () => void) {
  if (typeof window.matchMedia !== 'function') return () => undefined;
  const query = window.matchMedia(FINE_POINTER);
  query.addEventListener('change', changed);
  return () => {
    query.removeEventListener('change', changed);
  };
}

/** Whether the main pointer is a mouse or trackpad (no `matchMedia`, as in tests: yes). */
function useFinePointer(): boolean {
  return useSyncExternalStore(subscribe, () =>
    typeof window.matchMedia === 'function' ? window.matchMedia(FINE_POINTER).matches : true,
  );
}

/** Between the row and the menu a long press or a key opens under it (px). */
const GAP = 4;

interface RowContextMenuProps {
  /** The entries, in order, as a `NavMenu`'s. With none there is no menu. */
  items: readonly NavMenuItem[];
  /** Goes into the history entry that an entry's `to` opens. */
  state?: unknown;
  /**
   * Opens it on touch too, by holding a finger on the row for half a second. For a row that isn't
   * swiped. The browser's own long press (the iOS link preview, dragging the link) is off then.
   */
  longPress?: boolean;
  /** Off: right-click shows the browser's own menu. */
  disabled?: boolean;
  /** The row (one element, which receives the right-click). */
  children: ReactNode;
}

/**
 * Right-click on a row → a small menu at the pointer (e.g. «Удалить»), as on the Mac. Keyboard: the
 * context-menu key or Shift+F10 opens it under the row, arrows move, Enter picks, Esc closes and the
 * focus goes back to the row. On a touch screen a long press does nothing (the row is swiped
 * instead), unless `longPress`: then it opens the menu under the row (above it near the bottom of
 * the screen), and until the menu closes the rest of the page is out of reach: a tap there only
 * closes it. The row has `data-state="open"` meanwhile.
 */
export function RowContextMenu({
  items,
  state,
  longPress = false,
  disabled = false,
  children,
}: RowContextMenuProps) {
  const fine = useFinePointer();
  const navigate = useScopedNavigate();
  const off = disabled || items.length === 0 || (!fine && !longPress);
  const [open, setOpen] = useState(false);
  /** The row's height when the menu goes under it, `undefined` when it goes at the pointer. */
  const [rowHeight, setRowHeight] = useState<number>();
  /** A `contextmenu` asked for the menu, not Radix's own long press (0.7 s, on every touch). */
  const asked = useRef(false);
  /** The menu is being opened under the row. */
  const underRow = useRef(false);
  /** What gets the focus once the menu closes. */
  const opener = useRef<HTMLElement | null>(null);
  const picked = useRef<NavMenuItem | null>(null);
  /** The menu closed because something outside it was used: the row doesn't take the focus. */
  const left = useRef(false);
  /** The tap began on the backdrop: not the end of the long press that opened the menu. */
  const tapped = useRef(false);

  function closeByTap() {
    if (tapped.current) {
      left.current = true;
      setOpen(false);
    }
    tapped.current = false;
  }

  /** Radix opens the menu only from a `contextmenu` on the row, at its point: the row's middle. */
  function openUnderRow(row: HTMLElement, x: number) {
    const { top, height } = row.getBoundingClientRect();
    underRow.current = true;
    row.dispatchEvent(
      new window.MouseEvent('contextmenu', {
        bubbles: true,
        cancelable: true,
        clientX: x,
        clientY: top + height / 2,
      }),
    );
    underRow.current = false;
  }
  const hold = useLongPress(openUnderRow);

  function onContextMenu(event: MouseEvent<HTMLElement>) {
    if (off) return;
    if (longPress) hold.onContextMenu(event);
    if (event.defaultPrevented) return;
    asked.current = true;
    left.current = false;
    tapped.current = false;
    picked.current = null;
    opener.current = focusTarget(event.currentTarget);
    setRowHeight(underRow.current ? event.currentTarget.getBoundingClientRect().height : undefined);
  }

  // Browsers on the Mac have no key for it.
  function onKeyDown(event: KeyboardEvent<HTMLElement>) {
    if (off || !(event.key === 'ContextMenu' || (event.key === 'F10' && event.shiftKey))) return;
    event.preventDefault();
    openUnderRow(event.currentTarget, event.currentTarget.getBoundingClientRect().left + 16);
  }

  return (
    <ContextMenu.Root
      modal={longPress}
      open={open}
      onOpenChange={(next) => {
        if (next && !asked.current) return;
        asked.current = false;
        setOpen(next);
      }}
    >
      <ContextMenu.Trigger
        asChild
        disabled={off}
        onContextMenu={onContextMenu}
        onKeyDown={onKeyDown}
        {...(longPress && {
          draggable: false,
          onPointerDown: off ? undefined : hold.onPointerDown,
          onPointerMove: hold.onPointerMove,
          onPointerUp: hold.onPointerUp,
          onPointerCancel: hold.onPointerCancel,
          onClickCapture: (event: MouseEvent<HTMLElement>) => {
            // The click of the finger that opened the menu.
            if (!open) return;
            event.preventDefault();
            event.stopPropagation();
          },
        })}
      >
        {children}
      </ContextMenu.Trigger>
      <ContextMenu.Portal>
        {/* Radix closes the menu as the finger goes down, and the rest of the tap would open the row
            under it: this takes the whole tap. */}
        {longPress && open && (
          <div
            data-menu-backdrop
            className="fixed inset-0 z-40"
            style={{ pointerEvents: 'auto' }}
            onPointerDown={() => {
              tapped.current = true;
            }}
            onClick={closeByTap}
            onContextMenu={(event) => {
              event.preventDefault();
              closeByTap();
            }}
          />
        )}
      </ContextMenu.Portal>
      <ContextMenu.Portal>
        <ContextMenu.Content
          className={MENU}
          collisionPadding={8}
          {...(rowHeight !== undefined && { side: 'bottom', sideOffset: rowHeight / 2 + GAP })}
          onPointerDownOutside={(event) => {
            if (longPress) event.preventDefault();
          }}
          onInteractOutside={(event) => {
            if (!event.defaultPrevented) left.current = true;
          }}
          onCloseAutoFocus={(event) => {
            event.preventDefault();
            if (!left.current) opener.current?.focus({ preventScroll: true });
            // Only now: a sheet the entry opens gives the focus back to what has it, the row.
            const item = picked.current;
            picked.current = null;
            if (item === null) return;
            if ('to' in item) void navigate(item.to, { state });
            else item.onSelect();
          }}
        >
          {items.map((item) => (
            <ContextMenu.Item
              key={item.label}
              onSelect={() => {
                picked.current = item;
              }}
              className={menuItemClasses(item)}
            >
              {item.label}
            </ContextMenu.Item>
          ))}
        </ContextMenu.Content>
      </ContextMenu.Portal>
    </ContextMenu.Root>
  );
}

/** What has the focus in the row, or the first thing in it that can. */
function focusTarget(row: HTMLElement): HTMLElement | null {
  const focused = document.activeElement;
  if (focused instanceof HTMLElement && row.contains(focused)) return focused;
  const controls = 'a[href], button:not(:disabled)';
  return row.matches(controls) ? row : row.querySelector<HTMLElement>(controls);
}
