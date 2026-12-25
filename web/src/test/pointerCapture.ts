/** jsdom has no pointer capture: which element has each pointer (`setPointerCapture`), by its id. */
const captured = new Map<number, Element>();

/** Gives elements `setPointerCapture`, which `touch` (swipe.ts) follows. */
export function installPointerCapture() {
  Element.prototype.setPointerCapture = function (this: Element, pointerId: number) {
    captured.set(pointerId, this);
  };
}

/** The element that has captured the pointer, if one has: its next events go there. */
export function capturedBy(pointerId: number): Element | undefined {
  return captured.get(pointerId);
}

/** The pointer went down or was lifted: nothing has it. */
export function releaseCapture(pointerId: number) {
  captured.delete(pointerId);
}
