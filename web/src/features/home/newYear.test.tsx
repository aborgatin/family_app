import { screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { anna, invitesHandler, masha, membersHandler, sessionHandler } from '@/test/fixtures';
import { bringToForeground } from '@/test/foreground';
import { moduleTiles } from '@/test/home';
import { renderApp } from '@/test/renderApp';
import { server } from '@/test/server';
import { syncServer } from '@/test/syncServer';

/** Home as Anna sees it on this day, with one Child. */
async function openHome(now: Date) {
  vi.setSystemTime(now);
  renderApp('/');
  return {
    tiles: await moduleTiles(),
    child: await screen.findByRole('link', { name: /Маша/ }),
  };
}

/** The decorations are hidden from screen readers, so they are found by their data attributes. */
function hatsIn(element: HTMLElement): number {
  return element.querySelectorAll('[data-new-year-hat]').length;
}
function snowCapsOn(element: HTMLElement): number {
  return element.querySelectorAll('[data-snow-cap]').length;
}
function snow(): Element | null {
  return document.querySelector('[data-snow]');
}

describe('Home at New Year', () => {
  beforeEach(() => {
    localStorage.clear();
    vi.useFakeTimers({ toFake: ['Date'] });
    server.use(sessionHandler({ bootstrapRequired: false, member: anna }).handler);
    syncServer.seed('child', [masha]);
  });
  afterEach(() => {
    localStorage.clear();
    vi.useRealTimers();
  });

  it('counts the days, lays snow on every tile, puts a hat on every Child, and snows', async () => {
    const { tiles, child } = await openHome(new Date(2026, 11, 23, 12, 0));

    expect(screen.getByText('До Нового года 9 дней')).toBeInTheDocument();
    expect(tiles.map(snowCapsOn)).toEqual([1, 1, 1, 1, 1, 1]);
    expect(tiles.map(hatsIn)).toEqual([0, 0, 0, 0, 0, 0]);
    expect(hatsIn(child)).toBe(1);
    expect(snow()).toBeInTheDocument();
  });

  it.each([
    [new Date(2026, 11, 15, 0, 0), 'До Нового года 17 дней'],
    [new Date(2026, 11, 30, 12, 0), 'До Нового года 2 дня'],
    [new Date(2026, 11, 31, 23, 59), 'До Нового года 1 день'],
    [new Date(2027, 0, 1, 0, 0), 'С Новым годом!'],
    [new Date(2027, 0, 14, 23, 0), 'С Новым годом!'],
  ])('on %s says «%s»', async (now, text) => {
    await openHome(now);

    expect(screen.getByText(text)).toBeInTheDocument();
  });

  it.each([new Date(2026, 11, 14, 23, 0), new Date(2027, 0, 15, 0, 0)])(
    'looks as usual on %s',
    async (now) => {
      const { tiles, child } = await openHome(now);

      expect(screen.queryByText(/Нов(ого|ым) год/)).not.toBeInTheDocument();
      expect(tiles.map(snowCapsOn)).toEqual([0, 0, 0, 0, 0, 0]);
      expect(hatsIn(child)).toBe(0);
      expect(snow()).not.toBeInTheDocument();
    },
  );

  it('changes to the greeting when the app comes back to the foreground after midnight', async () => {
    await openHome(new Date(2026, 11, 31, 23, 0));
    expect(screen.getByText('До Нового года 1 день')).toBeInTheDocument();

    vi.setSystemTime(new Date(2027, 0, 1, 9, 0));
    bringToForeground();

    expect(await screen.findByText('С Новым годом!')).toBeInTheDocument();
  });

  it('goes away and comes back with «Новогодний режим» in Settings', async () => {
    const user = userEvent.setup();
    await openHome(new Date(2026, 11, 23, 12, 0));

    await user.click(screen.getByRole('link', { name: 'Настройки' }));
    await user.click(await screen.findByRole('link', { name: 'Оформление' }));
    const on = await screen.findByRole('switch', { name: 'Новогодний режим' });
    expect(on).toBeChecked();
    await user.click(on);
    expect(on).not.toBeChecked();
    await user.click(screen.getByRole('link', { name: 'Настройки' }));
    await user.click(await screen.findByRole('link', { name: 'Семья' }));

    const child = await screen.findByRole('link', { name: /Маша/ });
    expect((await moduleTiles()).map(snowCapsOn)).toEqual([0, 0, 0, 0, 0, 0]);
    expect(hatsIn(child)).toBe(0);
    expect(snow()).not.toBeInTheDocument();
    expect(screen.queryByText(/Нов(ого|ым) год/)).not.toBeInTheDocument();

    await user.click(screen.getByRole('link', { name: 'Настройки' }));
    await user.click(await screen.findByRole('link', { name: 'Оформление' }));
    const off = await screen.findByRole('switch', { name: 'Новогодний режим' });
    expect(off).not.toBeChecked();
    await user.click(off);
    await user.click(screen.getByRole('link', { name: 'Настройки' }));
    await user.click(await screen.findByRole('link', { name: 'Семья' }));

    expect(await screen.findByText('До Нового года 9 дней')).toBeInTheDocument();
    expect(snow()).toBeInTheDocument();
  });

  /** Flips «Новогодний режим» in Settings on this day, then closes the app. */
  async function flipOn(now: Date) {
    vi.setSystemTime(now);
    const app = renderApp('/settings/appearance');
    await userEvent.setup().click(await screen.findByRole('switch', { name: 'Новогодний режим' }));
    app.unmount();
  }

  it('stays off after a restart, until the next season', async () => {
    await flipOn(new Date(2026, 11, 23, 12, 0));

    vi.setSystemTime(new Date(2027, 0, 14, 12, 0));
    const app = renderApp('/');
    await moduleTiles();
    expect(snow()).not.toBeInTheDocument();
    app.unmount();

    await openHome(new Date(2027, 11, 15, 12, 0));
    expect(snow()).toBeInTheDocument();
  });

  it('can be shown out of season, with the days left', async () => {
    await flipOn(new Date(2027, 6, 1, 12, 0));

    await openHome(new Date(2027, 6, 1, 12, 0));

    expect(screen.getByText('До Нового года 184 дня')).toBeInTheDocument();
    expect(snow()).toBeInTheDocument();
  });

  it('turned on out of season, still turns off by itself after the next one', async () => {
    await flipOn(new Date(2027, 6, 1, 12, 0));

    await openHome(new Date(2028, 0, 15, 12, 0));

    expect(snow()).not.toBeInTheDocument();
  });

  it('turns its switch off by itself on 15 January', async () => {
    vi.setSystemTime(new Date(2027, 0, 14, 23, 0));
    renderApp('/settings/appearance');
    const mode = await screen.findByRole('switch', { name: 'Новогодний режим' });
    expect(mode).toBeChecked();

    vi.setSystemTime(new Date(2027, 0, 15, 9, 0));
    bringToForeground();

    await waitFor(() => {
      expect(mode).not.toBeChecked();
    });
  });

  it('leaves the Children in Settings without hats', async () => {
    vi.setSystemTime(new Date(2026, 11, 23, 12, 0));
    server.use(membersHandler([anna]), invitesHandler([]));
    renderApp('/settings/family');

    const children = await screen.findByRole('region', { name: 'Дети' });
    await within(children).findByText('Маша');
    expect(hatsIn(document.body)).toBe(0);
  });
});
