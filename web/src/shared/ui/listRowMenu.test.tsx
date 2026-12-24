import { createEvent, fireEvent, render, screen } from '@testing-library/react';
import { MemoryRouter } from 'react-router';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { fakeTimeUser, pass } from '@/test/fakeTime';
import { ListRow } from './ListRow';

// A `ListRow`'s `menu` with no entries, which no List's row on the screen has for long: its Pins
// are read by then. The menu itself is tested on the Lists' rows (features/lists/rowMenu.test.tsx).

beforeEach(() => {
  vi.useFakeTimers({ toFake: ['setTimeout', 'clearTimeout'], shouldAdvanceTime: true });
});
afterEach(() => {
  vi.useRealTimers();
});

describe('A row whose menu has no entries', () => {
  it('opens none, and a right-click is left to the browser', async () => {
    const user = fakeTimeUser();
    render(
      <MemoryRouter>
        <ListRow to="/lists/1" title="Продукты" menu={[]} />
      </MemoryRouter>,
    );
    const row = screen.getByRole('link', { name: 'Продукты' });

    await user.pointer({ keys: '[TouchA>]', target: row });
    await pass(1_000);
    expect(screen.queryByRole('menu')).not.toBeInTheDocument();
    await user.pointer('[/TouchA]');

    row.focus();
    await user.keyboard('{ContextMenu}');
    const rightClick = createEvent.contextMenu(row);
    fireEvent(row, rightClick);
    expect(rightClick.defaultPrevented).toBe(false);
    expect(screen.queryByRole('menu')).not.toBeInTheDocument();
  });
});
