import { vi } from 'vitest';

/** How wide a strip is, and so each of its pictures, once `layOutStrips` lays them out. */
const WIDTH = 400;

/**
 * jsdom has no layout: gives every element the width of one picture, and has a scroll asked for
 * arrive at once, as with reduced motion. Undone by `vi.restoreAllMocks()`.
 */
export function layOutStrips() {
  vi.spyOn(HTMLElement.prototype, 'clientWidth', 'get').mockReturnValue(WIDTH);
  spyOnScrollTo().mockImplementation(function (this: Element, to?: ScrollToOptions | number) {
    scrollStrip(this, (typeof to === 'object' ? (to.left ?? 0) : 0) / WIDTH);
  });
}

/** After `layOutStrips`: a scroll asked for only begins, and the test moves the strip itself. */
export function scrollSlowly() {
  spyOnScrollTo().mockImplementation(() => undefined);
}

function spyOnScrollTo() {
  // jsdom has no such method, and only one that is there can be spied on.
  if (!('scrollTo' in Element.prototype)) {
    Object.defineProperty(Element.prototype, 'scrollTo', {
      value: () => undefined,
      configurable: true,
      writable: true,
    });
  }
  return vi.spyOn(Element.prototype, 'scrollTo');
}

/** Scrolls the strip sideways as a finger does: to its `place`th picture from 0, or between two. */
export function scrollStrip(strip: Element, place: number) {
  strip.scrollLeft = place * WIDTH;
  strip.dispatchEvent(new Event('scroll', { bubbles: true }));
}
