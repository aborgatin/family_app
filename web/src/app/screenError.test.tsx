import { screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { reloadPage } from '@/shared/browser';
import { anna, sessionHandler } from '@/test/fixtures';
import { renderApp } from '@/test/renderApp';
import { server } from '@/test/server';
import { backIndicator, touch } from '@/test/swipe';
import { updatingApp } from '@/test/updatingApp';

// jsdom can't reload a page, so the reload itself is recorded here.
vi.mock('@/shared/browser', () => ({ leavePage: vi.fn(), postPage: vi.fn(), reloadPage: vi.fn() }));
// No screen throws on purpose: «Идеи» stands in for one with a bug.
vi.mock('@/features/ideas', async (importOriginal) => ({
  ...(await importOriginal<typeof import('@/features/ideas')>()),
  IdeasPage: () => {
    throw new Error('A bug in the screen');
  },
}));

let app: ReturnType<typeof updatingApp>;

beforeEach(() => {
  // React and the router report the caught error.
  vi.spyOn(console, 'error').mockImplementation(() => undefined);
  server.use(sessionHandler({ bootstrapRequired: false, member: anna }).handler);
  app = updatingApp({ check: 'newVersion' });
});
afterEach(() => {
  app.stop();
  vi.mocked(reloadPage).mockReset();
  vi.restoreAllMocks();
});

describe('a screen that throws', () => {
  it('says «Что-то пошло не так», and only «Обновить» reloads it', async () => {
    const user = userEvent.setup();
    renderApp('/ideas');

    expect(await screen.findByRole('alert')).toHaveTextContent('Что-то пошло не так');
    expect(app.update).not.toHaveBeenCalled();
    expect(app.reload).not.toHaveBeenCalled();
    expect(reloadPage).not.toHaveBeenCalled();

    await user.click(screen.getByRole('button', { name: 'Обновить' }));
    expect(reloadPage).toHaveBeenCalledTimes(1);
  });

  it('«На главную» opens Home', async () => {
    const user = userEvent.setup();
    const { location } = renderApp('/ideas');

    await user.click(await screen.findByRole('link', { name: 'На главную' }));

    expect(await screen.findByRole('region', { name: 'Закреплённые' })).toBeInTheDocument();
    expect(location()).toBe('/');
  });

  it('has no back button, so a swipe right does nothing', async () => {
    const { location } = renderApp('/ideas');

    const finger = touch(await screen.findByRole('alert'), [100, 300]).move(250, 300);
    expect(backIndicator()).toBe('none');
    finger.lift();

    expect(screen.getByRole('alert')).toHaveTextContent('Что-то пошло не так');
    expect(location()).toBe('/ideas');
  });
});
