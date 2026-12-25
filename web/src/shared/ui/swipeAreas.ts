/**
 * Where and when swiping back or between tabs (`SwipeBack`) leaves a touch alone. The state is read
 * from the page as it is: open overlays by their role, the rest by the attributes here.
 */

const OWN_SWIPES_MARK = 'data-own-swipes';
const OWN_LEFT_SWIPES_MARK = 'data-own-left-swipes';
const EDIT_MODE_MARK = 'data-edit-mode';
const ROW_OPEN_MARK = 'data-row-open';

/**
 * Spread onto an element that handles its own sideways swipes (a drag handle, a strip of pictures):
 * a touch that starts in it never goes back or changes the tab.
 */
export const OWN_SWIPES = { [OWN_SWIPES_MARK]: '' };

/** Spread onto a row that a swipe to the left opens: that swipe never changes the tab. */
export const OWN_LEFT_SWIPES = { [OWN_LEFT_SWIPES_MARK]: '' };

/** Spread onto a list while its edit mode is on: `SwipeBack` is off on the whole screen. */
export const IN_EDIT_MODE = { [EDIT_MODE_MARK]: '' };

/** Spread onto a row while its «Удалить» is revealed: a swipe right anywhere only closes it. */
export const ROW_OPEN = { [ROW_OPEN_MARK]: '' };

/** Whether a touch that starts on `target` belongs to what is there: its own swipes, a video, text. */
export function keepsTouch(target: EventTarget | null): boolean {
  if (!(target instanceof Element)) return false;
  if (target.closest(`[${OWN_SWIPES_MARK}], video`) !== null) return true;
  const field = focusedTextField();
  return field !== undefined && field === target;
}

/** Whether a swipe to the left that starts on `target` belongs to what is there. */
export function keepsLeftSwipe(target: EventTarget | null): boolean {
  return target instanceof Element && target.closest(`[${OWN_LEFT_SWIPES_MARK}]`) !== null;
}

/**
 * Whether a row's «Удалить» is revealed. To ask as the finger goes down: the touch itself closes the
 * row.
 */
export function isRowOpen(): boolean {
  return document.querySelector(`[${ROW_OPEN_MARK}]`) !== null;
}

/**
 * Whether the page is busy with something else than its screen: a sheet, menu or question is open,
 * a list is in edit mode, text is selected, or the page is zoomed in, where a finger moves it.
 */
export function pageKeepsTouches(): boolean {
  return (
    document.querySelector(
      `[role="dialog"], [role="alertdialog"], [role="menu"], [${EDIT_MODE_MARK}]`,
    ) !== null ||
    isTextSelected() ||
    isZoomedIn()
  );
}

/** Whether the Member has zoomed the page in (a hair over 1 is rounding). */
export function isZoomedIn(): boolean {
  return (window.visualViewport?.scale ?? 1) > 1.01;
}

function isTextSelected(): boolean {
  if (window.getSelection()?.isCollapsed === false) return true;
  const field = focusedTextField();
  // `null` in a field whose text can't be selected (a date).
  return field !== undefined && field.selectionStart !== field.selectionEnd;
}

/** The field being written in, not a switch or a segment, which are inputs too. */
function focusedTextField(): HTMLInputElement | HTMLTextAreaElement | undefined {
  const focused = document.activeElement;
  if (focused instanceof HTMLTextAreaElement) return focused;
  if (focused instanceof HTMLInputElement && !NOT_TEXT.has(focused.type)) return focused;
  return undefined;
}

const NOT_TEXT = new Set(['checkbox', 'radio', 'button', 'submit', 'file']);
