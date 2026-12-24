import { act, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { anna, sessionHandler } from '@/test/fixtures';
import { renderApp } from '@/test/renderApp';
import { server } from '@/test/server';
import { updatingApp } from '@/test/updatingApp';

// An address this version of the app doesn't have (#232): a push may open a screen that is new in
// a release the phone hasn't taken yet.
const UNKNOWN = '/new-screen/7?tab=2#end';

let app: ReturnType<typeof updatingApp> | undefined;

beforeEach(() => {
  server.use(sessionHandler({ bootstrapRequired: false, member: anna }).handler);
});
afterEach(() => {
  vi.useRealTimers();
  app?.stop();
  app = undefined;
});

describe('an unknown address', () => {
  it.each([
    ['there is no new version', { check: 'nothing' }],
    ['the check fails offline', { check: 'offline' }],
    ['no worker is registered', { registered: false }],
    ['no worker controls the page, which then came from the server', { controlled: false }],
  ] as const)('says «Такой страницы нет» when %s', async (_, device) => {
    const user = userEvent.setup();
    app = updatingApp(device);
    const { location } = renderApp(UNKNOWN);

    expect(await screen.findByText('Такой страницы нет')).toBeInTheDocument();
    expect(app.reload).not.toHaveBeenCalled();

    await user.click(screen.getByRole('link', { name: 'На главную' }));
    expect(await screen.findByRole('region', { name: 'Закреплённые' })).toBeInTheDocument();
    expect(location()).toBe('/');
  });

  it('says «Обновляем приложение…» while a new version installs, then reloads once, here', async () => {
    app = updatingApp({ check: 'newVersion' });
    const { location } = renderApp(UNKNOWN);

    expect(await screen.findByText('Обновляем приложение…')).toBeInTheDocument();
    await waitFor(() => {
      expect(app?.update).toHaveBeenCalled();
    });
    // The Member may touch the screen: it has nothing to lose, unlike the others (#126).
    app.touch();
    expect(app.reload).not.toHaveBeenCalled();
    app.newWorkerTakesOver();
    app.newWorkerTakesOver();

    expect(app.reload).toHaveBeenCalledTimes(1);
    expect(location()).toBe(UNKNOWN);
    expect(screen.getByText('Обновляем приложение…')).toBeInTheDocument();
  });

  it.each([
    ['is still installing', 'newVersion'],
    ['is still being looked for', 'hangs'],
  ] as const)(
    'says «Не удалось обновить» when after 15 s the new version %s, and «Попробовать ещё раз» starts over',
    async (_, check) => {
      vi.useFakeTimers({ toFake: ['setTimeout', 'clearTimeout'], shouldAdvanceTime: true });
      const user = userEvent.setup({ advanceTimers: vi.advanceTimersByTime });
      app = updatingApp({ check });
      renderApp(UNKNOWN);
      await waitFor(() => {
        expect(app?.update).toHaveBeenCalledTimes(1);
      });

      await act(() => vi.advanceTimersByTimeAsync(13_000));
      expect(screen.getByText('Обновляем приложение…')).toBeInTheDocument();
      await act(() => vi.advanceTimersByTimeAsync(2_000));
      expect(screen.getByRole('alert')).toHaveTextContent('Не удалось обновить');

      await user.click(screen.getByRole('button', { name: 'Попробовать ещё раз' }));
      expect(screen.getByText('Обновляем приложение…')).toBeInTheDocument();
      await waitFor(() => {
        expect(app?.update).toHaveBeenCalledTimes(2);
      });
      await act(() => vi.advanceTimersByTimeAsync(13_000));
      expect(screen.getByText('Обновляем приложение…')).toBeInTheDocument();
      app.newWorkerTakesOver();
      expect(app.reload).toHaveBeenCalledTimes(1);
    },
  );

  it('keeps saying «Обновляем приложение…» until the reload it asked for happens', async () => {
    vi.useFakeTimers({ toFake: ['setTimeout', 'clearTimeout'], shouldAdvanceTime: true });
    app = updatingApp({ check: 'hangs' });
    renderApp(UNKNOWN);
    await waitFor(() => {
      expect(app?.update).toHaveBeenCalled();
    });

    app.newWorkerTakesOver();
    expect(app.reload).toHaveBeenCalledTimes(1);
    await act(() => vi.advanceTimersByTimeAsync(20_000));

    expect(screen.getByText('Обновляем приложение…')).toBeInTheDocument();
  });

  it('reloads at once, without a check, when a new worker took over the page earlier', async () => {
    app = updatingApp({ check: 'nothing' });
    const { router } = renderApp('/');
    await screen.findByRole('region', { name: 'Закреплённые' });
    // In the middle of something, so Home waits for the next return to the app (#126).
    app.touch();
    app.newWorkerTakesOver();
    expect(app.reload).not.toHaveBeenCalled();

    await act(() => router.navigate(UNKNOWN));

    expect(app.reload).toHaveBeenCalledTimes(1);
    expect(app.update).not.toHaveBeenCalled();
    expect(screen.getByText('Обновляем приложение…')).toBeInTheDocument();
  });

  it('checks again after that reload: the screen may be in a version newer still', async () => {
    app = updatingApp();
    const old = renderApp('/');
    await screen.findByRole('region', { name: 'Закреплённые' });
    app.touch();
    app.newWorkerTakesOver();
    await act(() => old.router.navigate(UNKNOWN));
    old.unmount();
    app.stop();

    app = updatingApp({ check: 'newVersion' });
    renderApp(UNKNOWN);

    expect(await screen.findByText('Обновляем приложение…')).toBeInTheDocument();
    await waitFor(() => {
      expect(app?.update).toHaveBeenCalledTimes(1);
    });
  });

  it('reloads once when a new worker took over while the page was still loading', async () => {
    app = updatingApp({ check: 'nothing', outdated: true });
    const old = renderApp(UNKNOWN);
    await waitFor(() => {
      expect(app?.reload).toHaveBeenCalledTimes(1);
    });
    expect(screen.getByText('Обновляем приложение…')).toBeInTheDocument();
    old.unmount();
    app.stop();

    app = updatingApp({ check: 'nothing', outdated: true });
    renderApp(UNKNOWN);

    expect(await screen.findByText('Такой страницы нет')).toBeInTheDocument();
    expect(app.reload).not.toHaveBeenCalled();
  });

  it('never reloads in a loop: still unknown after the update, it says «Такой страницы нет»', async () => {
    const user = userEvent.setup();
    app = updatingApp({ check: 'newVersion' });
    const old = renderApp(UNKNOWN);
    await waitFor(() => {
      expect(app?.update).toHaveBeenCalled();
    });
    app.newWorkerTakesOver();
    expect(app.reload).toHaveBeenCalledTimes(1);

    // The page loads again, and yet another version is found.
    old.unmount();
    app.stop();
    app = updatingApp({ check: 'newVersion' });
    const { router } = renderApp(UNKNOWN);
    expect(await screen.findByText('Такой страницы нет')).toBeInTheDocument();
    expect(app.update).not.toHaveBeenCalled();

    // A later visit looks for an update again.
    await user.click(screen.getByRole('link', { name: 'На главную' }));
    await screen.findByRole('region', { name: 'Закреплённые' });
    await act(() => router.navigate(UNKNOWN));
    expect(await screen.findByText('Обновляем приложение…')).toBeInTheDocument();
    await waitFor(() => {
      expect(app?.update).toHaveBeenCalledTimes(1);
    });
  });

  it('looks for an update at another unknown address, right after the reload at this one', async () => {
    app = updatingApp({ check: 'newVersion' });
    const old = renderApp(UNKNOWN);
    // Its text comes a moment before it watches for the new version.
    await waitFor(() => {
      expect(app?.update).toHaveBeenCalled();
    });
    app.newWorkerTakesOver();
    old.unmount();
    app.stop();
    app = updatingApp({ check: 'newVersion' });
    const { router } = renderApp(UNKNOWN);
    await screen.findByText('Такой страницы нет');

    await act(() => router.navigate('/another-new-screen'));

    expect(await screen.findByText('Обновляем приложение…')).toBeInTheDocument();
  });

  it('sends a logged-out Member to /login, and nothing updates', async () => {
    server.use(sessionHandler({ bootstrapRequired: false, member: null }).handler);
    app = updatingApp({ check: 'newVersion' });
    const { location } = renderApp(UNKNOWN);

    expect(await screen.findByRole('button', { name: 'Войти' })).toBeInTheDocument();
    expect(location()).toBe('/login');
    expect(app.update).not.toHaveBeenCalled();
  });
});
