import { vi } from 'vitest';

/** How tall jsdom's lines are once `layOutLines` lays them out. */
const LINE = 20;

/**
 * jsdom has no layout: gives every element cut after some lines (`-webkit-line-clamp`) the height of
 * its text, `perLine` characters a line, so a `CutText` can tell whether it is cut. `resize` lays
 * them out again with another width and tells who watches. Undone by `vi.restoreAllMocks()` and
 * `vi.unstubAllGlobals()`.
 */
export function layOutLines(perLine: number) {
  let width = perLine;
  const watching = new Set<() => void>();
  vi.stubGlobal(
    'ResizeObserver',
    class {
      private readonly tell: () => void;
      constructor(tell: () => void) {
        this.tell = tell;
      }
      observe() {
        watching.add(this.tell);
      }
      unobserve() {
        watching.delete(this.tell);
      }
      disconnect() {
        watching.delete(this.tell);
      }
    },
  );
  const lines = (element: Element) =>
    element.textContent
      .split('\n')
      .reduce((sum, line) => sum + Math.max(1, Math.ceil(line.length / width)), 0);
  vi.spyOn(Element.prototype, 'scrollHeight', 'get').mockImplementation(function (this: Element) {
    return lines(this) * LINE;
  });
  vi.spyOn(Element.prototype, 'clientHeight', 'get').mockImplementation(function (this: Element) {
    const most = Number(this.getAttribute('data-lines') ?? Infinity);
    return Math.min(lines(this), most) * LINE;
  });
  return {
    resize(next: number) {
      width = next;
      watching.forEach((tell) => {
        tell();
      });
    },
  };
}
