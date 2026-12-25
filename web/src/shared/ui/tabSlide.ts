import type { Direction } from './sidewaysSwipe';

/**
 * The slide of a swipe between tabs (`SwipeBack`): what a tab holds (`TabContent`) follows the
 * finger, then either turns to the next tab or returns. It moves the elements themselves, not React
 * state, so that a finger redraws no screen. With reduced motion nothing slides.
 */

const CONTENT_MARK = 'data-tab-content';
/** Marks the element that slides: `TabContent` spreads it. */
export const TAB_CONTENT = { [CONTENT_MARK]: '' };

const TIMING = { duration: 250, easing: 'ease-out' } as const;
/** Between the tab that leaves and the one that comes (px). */
const GAP = 32;
/** With no tab on that side, the content gives only this part of the finger's way. */
const RESISTANCE = 0.2;

/** How far (px) the content is from its place now. */
let moved = 0;

/** Moves the content with the finger, `by` px from where it began. */
export function slideTab(by: number, hasTabThere: boolean) {
  const content = tabContent();
  if (content === null || isMotionReduced()) return;
  stop(content);
  moved = hasTabThere ? by : by * RESISTANCE;
  content.style.transform = shift(moved);
}

/** Returns the content to its place, if a finger moved it. */
export function returnTab() {
  const from = moved;
  const content = letGo();
  if (content !== null && from !== 0) animate(content, from, 0);
}

/** Runs `change`, which shows another tab: the old one leaves where the finger went, the new follows. */
export function turnTab(towards: Direction, change: () => void) {
  const from = moved;
  const content = letGo();
  if (content === null || isMotionReduced() || typeof content.animate !== 'function') {
    change();
    return;
  }
  stop(content);
  const old = content.cloneNode(true) as HTMLElement;
  old.removeAttribute(CONTENT_MARK);
  old.inert = true;
  old.setAttribute('aria-hidden', 'true');
  Object.assign(old.style, { position: 'absolute', insetInline: '0', top: '0' });
  change();
  const way = (content.offsetWidth + GAP) * (towards === 'left' ? -1 : 1);
  content.parentElement?.append(old);
  const leaving = animate(old, from, way);
  const remove = () => {
    old.remove();
  };
  leaving?.addEventListener('finish', remove);
  leaving?.addEventListener('cancel', remove);
  animate(content, from - way, 0);
}

function letGo(): HTMLElement | null {
  moved = 0;
  const content = tabContent();
  content?.style.removeProperty('transform');
  return content;
}

function tabContent(): HTMLElement | null {
  return document.querySelector<HTMLElement>(`[${CONTENT_MARK}]`);
}

/** Ends the slides still running, of the content and of the tab leaving beside it. */
function stop(content: HTMLElement) {
  for (const element of [...(content.parentElement?.children ?? [])]) {
    if (typeof element.getAnimations !== 'function') continue;
    for (const animation of element.getAnimations()) animation.cancel();
  }
}

/** jsdom has no `animate`: there the content is in its place at once. */
function animate(element: HTMLElement, from: number, to: number): Animation | undefined {
  if (typeof element.animate !== 'function' || isMotionReduced()) return undefined;
  return element.animate([{ transform: shift(from) }, { transform: shift(to) }], TIMING);
}

function shift(px: number): string {
  return `translateX(${String(px)}px)`;
}

function isMotionReduced(): boolean {
  return (
    typeof window.matchMedia === 'function' &&
    window.matchMedia('(prefers-reduced-motion: reduce)').matches
  );
}
