/**
 * jsdom has no pointer capture. The fingers on the screen by pointer id, each with the element that
 * has captured it, if one has.
 */
const capturers = new Map<number, Element | undefined>();

/** Gives elements `setPointerCapture`, which `touch` (swipe.ts) follows. It throws as a browser does. */
export function installPointerCapture() {
  Element.prototype.setPointerCapture = function (this: Element, pointerId: number) {
    if (!capturers.has(pointerId)) {
      throw new DOMException(`No pointer ${String(pointerId)} is down`, 'NotFoundError');
    }
    if (!this.isConnected) {
      throw new DOMException('The element is not in the page', 'InvalidStateError');
    }
    capturers.set(pointerId, this);
  };
}

/** The element that has captured the pointer: its next events go there. One that left the page lost it. */
export function capturedBy(pointerId: number): Element | undefined {
  const element = capturers.get(pointerId);
  return element?.isConnected === true ? element : undefined;
}

/** The pointer went down: from now on it can be captured. */
export function pointerIsDown(pointerId: number) {
  capturers.set(pointerId, undefined);
}

/** The pointer was lifted, or the browser took it over: nothing has it any more. */
export function pointerIsGone(pointerId: number) {
  capturers.delete(pointerId);
}

/** Lifts every finger, so that the next test starts with none on the screen. */
export function resetPointerCapture() {
  capturers.clear();
}
