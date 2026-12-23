import { fireEvent, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { beforeEach, describe, expect, it } from 'vitest';
import { anna, sessionHandler } from '@/test/fixtures';
import { folderRow, linkRow, linkRows, pagePictureIn } from '@/test/links';
import { renderApp } from '@/test/renderApp';
import { server } from '@/test/server';
import { announceChanges, syncServer } from '@/test/syncServer';

// A Link's preview (spec #235, ticket #263): the title and picture of its page, which the server
// reads some time after the Link is saved, on its row and its screen.

const ADDRESS = 'https://example.com/film';
const cinema = folderRow(1, 'Кино');
const bare = linkRow(1, cinema.id, ADDRESS, { note: 'На выходные' });
const pictured = { ...bare, pageTitle: 'Дюна — Кино', pictureId: 'a1' };
const PICTURE = '/api/links/pictures/a1';

beforeEach(() => {
  document.cookie = 'XSRF-TOKEN=token-from-server';
  server.use(sessionHandler({ bootstrapRequired: false, member: anna }).handler);
  syncServer.seed('folder', [cinema]);
});

const row = (name: RegExp) => screen.findByRole('link', { name });

/** The picture in `element`, drawn or not. */
function image(element: HTMLElement): HTMLElement {
  return within(element).getByRole('presentation', { hidden: true });
}

/** Everything a row takes room with: what must not change with the picture. */
function frame(element: HTMLElement): string | undefined {
  return element.querySelector('[data-row-picture] > span')?.className;
}

describe('A Link’s preview', () => {
  it('arrives on a row on show: the page’s title before the note, the picture once loaded', async () => {
    syncServer.seed('link', [bare]);
    renderApp(`/links/folders/${cinema.id}`);
    const before = await row(/На выходные/);
    expect(before.querySelector('img')).toBeNull();
    const room = frame(before);

    syncServer.change('link', bare.id, { pageTitle: 'Дюна — Кино', pictureId: 'a1' });
    await announceChanges();

    const after = await row(/Дюна — Кино/);
    expect(linkRows('Ссылки')).toEqual(['web · Дюна — Кино | example.com']);
    expect(pagePictureIn(after)).toBeUndefined();
    fireEvent.load(image(after));
    expect(pagePictureIn(after)).toBe(PICTURE);
    expect(frame(after)).toBe(room);
  });

  it('whose picture can’t be loaded shows the source’s icon', async () => {
    syncServer.seed('link', [pictured]);
    renderApp(`/links/folders/${cinema.id}`);
    const link = await row(/Дюна/);
    fireEvent.load(image(link));

    fireEvent.error(image(link));

    expect(pagePictureIn(link)).toBeUndefined();
    expect(link.querySelector('[data-source="web"] svg')).toBeInTheDocument();
  });

  it('is on the Link’s own screen, under the Member’s own title once there is one', async () => {
    syncServer.seed('link', [pictured]);
    const user = userEvent.setup();
    renderApp(`/links/${bare.id}`);
    await screen.findByRole('heading', { level: 1, name: 'Дюна — Кино' });
    const open = screen.getByRole('link', { name: /^Открыть/ });
    fireEvent.load(image(open));
    expect(pagePictureIn(open)).toBe(PICTURE);
    const title = screen.getByRole('textbox', { name: 'Название' });
    expect(title).toHaveValue('');
    expect(title).toHaveAttribute('placeholder', 'Дюна — Кино');

    await user.type(title, 'Песок{Enter}');
    expect(await screen.findByRole('heading', { level: 1, name: 'Песок' })).toBeInTheDocument();

    await user.clear(title);
    await user.keyboard('{Enter}');
    expect(
      await screen.findByRole('heading', { level: 1, name: 'Дюна — Кино' }),
    ).toBeInTheDocument();
    await waitFor(() => {
      expect(syncServer.operations('link').map(({ fields }) => fields)).toEqual([
        { title: 'Песок' },
        { title: null },
      ]);
    });
  });

  it('goes with the address it was of', async () => {
    syncServer.seed('link', [pictured]);
    const user = userEvent.setup();
    renderApp(`/links/${bare.id}`);
    const address = await screen.findByRole('textbox', { name: 'Адрес' });

    await user.clear(address);
    await user.type(address, 'https://example.com/book{Enter}');

    expect(await screen.findByRole('heading', { level: 1, name: 'Ссылка' })).toBeInTheDocument();
    expect(screen.getByRole('link', { name: /^Открыть/ }).querySelector('img')).toBeNull();
    await waitFor(() => {
      expect(syncServer.operations('link').map(({ fields }) => fields)).toEqual([
        { address: 'https://example.com/book' },
      ]);
    });
  });

  it('is found by the title shown only', async () => {
    syncServer.seed('link', [
      pictured,
      linkRow(2, cinema.id, 'https://example.com/b', { title: 'Песок', pageTitle: 'Дюна, книга' }),
    ]);
    const user = userEvent.setup();
    renderApp('/links');
    await row(/^Кино/);

    await user.type(screen.getByRole('searchbox'), 'дюна');

    await waitFor(() => {
      expect(linkRows('Найдено')).toEqual(['web · Дюна — Кино | Кино · example.com']);
    });
  });
});
