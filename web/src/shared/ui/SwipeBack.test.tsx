import { render, screen } from '@testing-library/react';
import { useState, type ReactNode } from 'react';
import { createMemoryRouter, RouterProvider } from 'react-router';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import '@/shared/i18n';
import { fakeTime } from '@/test/fakeTime';
import { backIndicator, LEFT, revealedDelete, swipe, touch } from '@/test/swipe';
import { AppShell } from './AppShell';
import { GroupedSection } from './GroupedSection';
import { Page } from './Page';
import { PictureStrip } from './PictureStrip';
import { SegmentedControl } from './SegmentedControl';
import { OWN_SWIPES } from './swipeAreas';
import { SwipeToDelete } from './SwipeToDelete';

// An area with sideways swipes of its own (`OWN_SWIPES`), which drag handles and
// strips of pictures have, and a row with «Удалить» on a screen with tabs, which no screen has yet. Swiping
// back and changing tabs are tested on the app's screens (app/swipeBack.test.tsx, swipeTabs.test.tsx).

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

  it.each([
    ['several pictures keep it: a swipe right moves between them', 3, 'Пост'],
    ['a single picture does not', 1, 'Папка'],
  ])('%s', async (_, count, opens) => {
    const items = Array.from({ length: count }, (__, n) => ({ src: `/picture/${String(n)}` }));
    renderPost(<PictureStrip items={items} />);

    swipe(await screen.findByRole('group', { name: 'Фотографии' }));

    expect(await screen.findByRole('heading', { level: 1, name: opens })).toBeInTheDocument();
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

describe('A row with «Удалить» on a screen with tabs', () => {
  function Tabs({ rowDisabled = false }: { rowDisabled?: boolean }) {
    const [tab, setTab] = useState('first');
    return (
      <>
        <GroupedSection>
          <SegmentedControl
            label="Вид"
            name="tab"
            tabs
            options={[
              { value: 'first', label: 'Первая' },
              { value: 'second', label: 'Вторая' },
            ]}
            value={tab}
            onChange={setTab}
          />
        </GroupedSection>
        <SwipeToDelete label="Удалить" onDelete={() => undefined} disabled={rowDisabled}>
          <span>Строка</span>
        </SwipeToDelete>
        <p>Текст</p>
      </>
    );
  }
  const tab = (name: string) => screen.getByRole('radio', { name });

  it('keeps a swipe left; one beside it changes the tab once the row is closed', async () => {
    renderPost(<Tabs />);
    const row = await screen.findByText('Строка');

    swipe(row, LEFT);
    expect(revealedDelete()).toBeInTheDocument();
    expect(tab('Первая')).toBeChecked();

    swipe(screen.getByText('Текст'), LEFT);
    expect(revealedDelete()).not.toBeInTheDocument();
    expect(tab('Первая')).toBeChecked();

    swipe(screen.getByText('Текст'), LEFT);
    expect(tab('Вторая')).toBeChecked();
  });

  it('leaves a swipe right to the tabs while closed, and only closes while open', async () => {
    renderPost(<Tabs />);
    const row = await screen.findByText('Строка');
    swipe(screen.getByText('Текст'), LEFT);
    swipe(row, LEFT);

    swipe(row);
    expect(revealedDelete()).not.toBeInTheDocument();
    expect(tab('Вторая')).toBeChecked();

    swipe(row);
    expect(tab('Первая')).toBeChecked();
  });

  it('leaves a swipe left to the tabs while its «Удалить» is off', async () => {
    renderPost(<Tabs rowDisabled />);

    swipe(await screen.findByText('Строка'), LEFT);

    expect(tab('Вторая')).toBeChecked();
  });
});
