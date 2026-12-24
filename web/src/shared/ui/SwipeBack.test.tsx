import { render, screen } from '@testing-library/react';
import type { ReactNode } from 'react';
import { createMemoryRouter, RouterProvider } from 'react-router';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { fakeTime } from '@/test/fakeTime';
import { backIndicator, swipe, touch } from '@/test/swipe';
import { AppShell } from './AppShell';
import { Page } from './Page';
import { OWN_SWIPES } from './swipeAreas';
import { SwipeToDelete } from './SwipeToDelete';

// An area with sideways swipes of its own (`OWN_SWIPES`), which so far only rows and
// drag handles have. Swiping back itself is tested on the app's screens (app/swipeBack.test.tsx).

beforeEach(() => {
  fakeTime();
});
afterEach(() => {
  vi.useRealTimers();
});

/** The screen «Пост» with `children`, opened from «Папка», where its back button leads. */
function renderPost(children: ReactNode) {
  const post = (
    <Page title="Пост" back={{ to: '/', title: 'Папка' }}>
      {children}
    </Page>
  );
  const router = createMemoryRouter(
    [
      {
        element: <AppShell />,
        children: [
          { path: '/', element: <Page title="Папка">{null}</Page> },
          { path: '/post', element: post },
        ],
      },
    ],
    { initialEntries: ['/post'] },
  );
  render(<RouterProvider router={router} />);
}

describe('An area that handles its own sideways swipes', () => {
  it('keeps a touch that starts anywhere in it; one beside it goes back', async () => {
    renderPost(
      <>
        <div {...OWN_SWIPES}>
          <span>Картинка</span>
        </div>
        <p>Текст</p>
      </>,
    );

    const finger = touch(await screen.findByText('Картинка'), [100, 300]).move(250, 300);
    expect(backIndicator()).toBe('none');
    finger.lift();
    expect(screen.getByRole('heading', { level: 1, name: 'Пост' })).toBeInTheDocument();

    swipe(screen.getByText('Текст'));
    expect(await screen.findByRole('heading', { level: 1, name: 'Папка' })).toBeInTheDocument();
  });

  it('is not a row whose «Удалить» is off: a swipe right on it goes back', async () => {
    renderPost(
      <SwipeToDelete label="Удалить" onDelete={() => undefined} disabled>
        <span>Без категории</span>
      </SwipeToDelete>,
    );

    swipe(await screen.findByText('Без категории'));

    expect(await screen.findByRole('heading', { level: 1, name: 'Папка' })).toBeInTheDocument();
  });
});
