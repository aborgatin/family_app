import { screen } from '@testing-library/react';
import type { UserEvent } from '@testing-library/user-event';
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

/**
 * Moves the row `name` of a `SortableList` with the keyboard, once it shows: `keys` between picking
 * its handle up and putting it down. Needs `layOutRows()`.
 */
export async function moveRow(user: UserEvent, name: string, keys: string): Promise<void> {
  (await screen.findByRole('button', { name: `Переместить «${name}»` })).focus();
  await user.keyboard(`[Space]${keys}[Space]`);
}
