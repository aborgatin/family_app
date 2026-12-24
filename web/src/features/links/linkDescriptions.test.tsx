import { screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { beforeEach, describe, expect, it } from 'vitest';
import { anna, sessionHandler } from '@/test/fixtures';
import { folderRow, linkRow, linkRows } from '@/test/links';
import { renderApp } from '@/test/renderApp';
import { server } from '@/test/server';
import { announceChanges, syncServer } from '@/test/syncServer';

// A Link's description (spec #279, ticket #281): what its page or post says beyond its title, or
// what a Member wrote instead, on its row, its screen and in the search. The posts are made up.

const cinema = folderRow(1, 'Кухня');
const TEXT = 'Кухня Пример: Сырники за 15 минут\nТворог, яйцо, мука\n\nЖарить на среднем огне';
const post = linkRow(2, cinema.id, 'https://www.instagram.com/p/abc/', {
  pageTitle: 'Сырники за 15 минут…',
  pageDescription: TEXT,
  note: 'На завтрак',
});
const bare = linkRow(1, cinema.id, 'https://example.com/a', { title: 'Чай' });

beforeEach(() => {
  document.cookie = 'XSRF-TOKEN=token-from-server';
  server.use(sessionHandler({ bootstrapRequired: false, member: anna }).handler);
  syncServer.seed('folder', [cinema]);
});

describe('A Link’s description', () => {
  it('is one line of its row, between the title and the source; a row without one has none', async () => {
    syncServer.seed('link', [bare, { ...post, pageDescription: null }]);
    renderApp(`/links/folders/${cinema.id}`);
    await screen.findByRole('link', { name: /^Сырники/ });
    expect(linkRows('Ссылки')).toEqual([
      'instagram · Сырники за 15 минут… | instagram.com',
      'web · Чай | example.com',
    ]);

    syncServer.change('link', post.id, { pageDescription: TEXT });
    await announceChanges();

    await waitFor(() => {
      expect(linkRows('Ссылки')).toEqual([
        `instagram · Сырники за 15 минут… | ${TEXT} | instagram.com`,
        'web · Чай | example.com',
      ]);
    });
  });

  it('is whole on the Link’s screen, between «Название» and «Заметка», only to read', async () => {
    syncServer.seed('link', [post]);
    renderApp(`/links/${post.id}`);

    const description = await screen.findByRole('textbox', { name: 'Описание' });

    expect(description).toHaveValue(TEXT);
    expect(description).toHaveAttribute('readonly');
    expect(screen.getAllByRole('textbox').map((field) => field.getAttribute('name'))).toEqual([
      'title',
      'description',
      'note',
    ]);
    expect(screen.getByRole('textbox', { name: 'Заметка' })).toHaveValue('На завтрак');
  });

  it('is not on the screen of a Link without one, nor of a video from a phone', async () => {
    const video = { ...linkRow(3, cinema.id, ''), address: null, videoId: 'b1', videoSize: 9 };
    syncServer.seed('link', [bare, video]);
    const { unmount } = renderApp(`/links/${bare.id}`);
    await screen.findByRole('textbox', { name: 'Заметка' });
    expect(screen.queryByRole('textbox', { name: 'Описание' })).toBeNull();
    unmount();

    renderApp(`/links/${video.id}`);
    await screen.findByRole('textbox', { name: 'Заметка' });
    expect(screen.queryByRole('textbox', { name: 'Описание' })).toBeNull();
  });

  it('is found by any of its words, the Members’ own instead of the page’s', async () => {
    const own = linkRow(3, cinema.id, 'https://example.com/b', {
      title: 'Пирог',
      description: 'К чаю',
      pageDescription: 'Жарить не нужно',
    });
    syncServer.seed('link', [bare, post, own]);
    const user = userEvent.setup();
    renderApp('/links');
    await screen.findByRole('link', { name: /^Кухня/ });
    const search = screen.getByRole('searchbox');

    await user.type(search, 'жарить');
    await waitFor(() => {
      expect(linkRows('Найдено')).toEqual([
        `instagram · Сырники за 15 минут… | ${TEXT} | Кухня · instagram.com`,
      ]);
    });

    await user.clear(search);
    await user.type(search, 'к чаю');
    await waitFor(() => {
      expect(linkRows('Найдено')).toEqual(['web · Пирог | К чаю | Кухня · example.com']);
    });
  });
});
