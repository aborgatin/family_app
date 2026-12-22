import { vi } from 'vitest';

/**
 * jsdom has no layout: lays every list out as a column of 44px rows, so dnd-kit can tell which row
 * the dragged one is over and keep it inside the list. Undone by `vi.restoreAllMocks()`.
 */
export function layOutRows() {
  vi.spyOn(Element.prototype, 'getBoundingClientRect').mockImplementation(function (this: Element) {
    const role = this.getAttribute('role');
    if (role === 'list') {
      return DOMRect.fromRect({ x: 0, y: 0, width: 390, height: this.children.length * 44 });
    }
    if (role !== 'listitem') return new DOMRect(); // jsdom's own answer
    const top = [...(this.parentElement?.children ?? [])].indexOf(this) * 44;
    return DOMRect.fromRect({ x: 0, y: top, width: 390, height: 44 });
  });
}
