import { render, screen } from '@testing-library/react';
import { createMemoryRouter, RouterProvider } from 'react-router';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { backIndicator, swipe, touch } from '@/test/swipe';
import { AppShell } from './AppShell';
import { Page } from './Page';
import { OWN_SWIPES } from './swipeAreas';

// An area with sideways swipes of its own (`OWN_SWIPES`), which so far only rows and
// drag handles have. Swiping back itself is tested on the app's screens (app/swipeBack.test.tsx).

beforeEach(() => {
  vi.useFakeTimers({ toFake: ['setTimeout', 'clearTimeout', 'Date'], shouldAdvanceTime: true });
});
afterEach(() => {
  vi.useRealTimers();
});

describe('An area that handles its own sideways swipes', () => {
  it('keeps a touch that starts anywhere in it; one beside it goes back', async () => {
    const page = (
      <Page title="Пост" back={{ to: '/', title: 'Папка' }}>
        <div {...OWN_SWIPES}>
          <span>Картинка</span>
        </div>
        <p>Текст</p>
      </Page>
    );
    const router = createMemoryRouter(
      [
        {
          element: <AppShell />,
          children: [
            { path: '/', element: <Page title="Папка">{null}</Page> },
            { path: '/post', element: page },
          ],
        },
      ],
      { initialEntries: ['/post'] },
    );
    render(<RouterProvider router={router} />);

    const finger = touch(await screen.findByText('Картинка'), [100, 300]).move(250, 300);
    expect(backIndicator()).toBe('none');
    finger.lift();
    expect(screen.getByRole('heading', { level: 1, name: 'Пост' })).toBeInTheDocument();

    swipe(screen.getByText('Текст'));
    expect(await screen.findByRole('heading', { level: 1, name: 'Папка' })).toBeInTheDocument();
  });
});
