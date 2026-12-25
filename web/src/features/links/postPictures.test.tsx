import { act, screen, waitFor, within } from '@testing-library/react';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { isAfter } from '@/test/dom';
import { anna, sessionHandler } from '@/test/fixtures';
import {
  folderRow,
  keptPage,
  keptPicture,
  linkRow,
  linkRows,
  type KeptPostSeed,
} from '@/test/links';
import { layOutStrips, scrollStrip } from '@/test/pictureStrip';
import { renderApp } from '@/test/renderApp';
import { server } from '@/test/server';
import { syncServer } from '@/test/syncServer';
import { layOutLines } from '@/test/textLines';

// The pictures of a Link's Kept page (spec #305, ticket #310): the first post's on the Link's
// screen, each post's under its text on the reading screen, and how many in a row.

const cinema = folderRow(1, 'Кино');
const post = linkRow(1, cinema.id, 'https://www.threads.com/@anna.kino/post/abc', {
  pageTitle: 'Зимние мультфильмы',
});
const LINK = `/links/${post.id}`;
const READING = `${LINK}/read`;
const address = (id: string) => `/api/links/kept-pages/pictures/${id}`;

beforeEach(() => {
  document.cookie = 'XSRF-TOKEN=token-from-server';
  server.use(sessionHandler({ bootstrapRequired: false, member: anna }).handler);
  syncServer.seed('folder', [cinema]);
  layOutLines(40);
  layOutStrips();
});
afterEach(() => {
  vi.restoreAllMocks();
  vi.unstubAllGlobals();
});

function seedKept(posts: KeptPostSeed[], link: Record<string, unknown> = {}) {
  const { page, summary } = keptPage(post, 'anna.kino', posts);
  syncServer.seed('link', [{ ...post, ...summary, ...link }]);
  syncServer.seed('kept_page', [page]);
}
const strips = () => screen.queryAllByRole('group', { name: 'Фотографии' });
/** The strip at this place on the screen, from 0. */
function strip(place: number): HTMLElement {
  const found = strips()[place];
  if (found === undefined) throw new Error(`no strip ${String(place)}`);
  return found;
}
/** The addresses of the pictures in `element`, in order. */
const shownIn = (element: Element) =>
  [...element.querySelectorAll('img')].map((picture) => picture.getAttribute('src'));
function expectBefore(a: Element, b: Element) {
  expect(isAfter(b, a)).toBe(true);
}
const carousel = (n: number) =>
  Array.from({ length: n }, (_, i) => keptPicture(`p${String(i + 1)}`));

describe('The screen of a Link', () => {
  it('shows a post’s pictures above its author and text, one at a time', async () => {
    seedKept([{ text: 'Для всей семьи', media: carousel(16) }]);
    renderApp(LINK);

    const text = await screen.findByText('Для всей семьи');
    expect(strips()).toHaveLength(1);
    expectBefore(strip(0), screen.getByText('anna.kino'));
    expectBefore(strip(0), text);
    expect(shownIn(strip(0))).toEqual(
      Array.from({ length: 16 }, (_, i) => address(`p${String(i + 1)}`)),
    );
    expect(screen.getByText('1/16')).toBeInTheDocument();
    act(() => {
      scrollStrip(strip(0), 3);
    });
    expect(screen.getByText('4/16')).toBeInTheDocument();
  });

  it('shows only the first post’s own', async () => {
    seedKept([
      { text: 'Начало', media: [keptPicture('first')] },
      { text: 'Дальше', media: carousel(3) },
    ]);
    renderApp(LINK);

    await screen.findByText('Начало');
    expect(strips().map(shownIn)).toEqual([[address('first')]]);
  });

  it('shows none when only later posts have some', async () => {
    seedKept(['Начало', { text: 'Дальше', media: carousel(3) }]);
    renderApp(LINK);

    await screen.findByText('Начало');
    expect(strips()).toEqual([]);
  });

  it('shows the author and the pictures of a post without text', async () => {
    seedKept([{ text: '', media: carousel(2) }]);
    renderApp(LINK);

    const section = await screen.findByRole('region', { name: 'anna.kino' });
    expect(within(section).getByText('anna.kino')).toBeInTheDocument();
    expect(strips()).toHaveLength(1);
    expect(screen.queryByRole('link', { name: 'Читать полностью' })).not.toBeInTheDocument();
  });

  it('has the video above them', async () => {
    seedKept([{ text: 'Раз', media: carousel(2) }], { videoId: 'v1', videoSize: 3e6 });
    renderApp(LINK);

    const video = await screen.findByLabelText('Зимние мультфильмы', { selector: 'video' });
    expectBefore(video, await screen.findByRole('group', { name: 'Фотографии' }));
  });

  it('opens the source from a video among them, and leaves out what it doesn’t know', async () => {
    seedKept([
      {
        text: 'Раз',
        media: [
          keptPicture('p1'),
          keptPicture('cover', { kind: 'VIDEO' }),
          keptPicture('sound', { kind: 'SOUND' }),
          keptPicture(null, { kind: 'VIDEO' }),
        ],
      },
    ]);
    renderApp(LINK);

    const video = await screen.findByRole('link', {
      name: 'Видео 2 из 3, откроется в источнике',
    });
    expect(video).toHaveAttribute('href', post.address);
    expect(shownIn(video)).toEqual([address('cover')]);
    expect(screen.getByRole('link', { name: /^Видео 3 из 3/ })).toHaveAttribute(
      'href',
      post.address,
    );
    expect(strips().map(shownIn)).toEqual([[address('p1'), address('cover')]]);
  });
});

describe('The reading screen', () => {
  it('shows each picture under the text of its post', async () => {
    seedKept([
      { text: 'Начало', media: [keptPicture('a')] },
      'Без фото',
      { text: '', media: [keptPicture('b'), keptPicture('c')] },
      { text: 'Конец', media: [keptPicture('d')] },
    ]);
    renderApp(READING);

    const last = await screen.findByText('Конец');
    expect(strips().map(shownIn)).toEqual([
      [address('a')],
      [address('b'), address('c')],
      [address('d')],
    ]);
    expectBefore(screen.getByText('Начало'), strip(0));
    expectBefore(strip(0), screen.getByText('Без фото'));
    expectBefore(screen.getByText('Без фото'), strip(1));
    expectBefore(strip(1), last);
    expectBefore(last, strip(2));
  });
});

describe('A Link’s row', () => {
  it('says how many pictures a single post has; of a thread, only its posts', async () => {
    const states: Record<string, unknown>[] = [
      { keptPosts: 1, keptPictures: 16 },
      { keptPosts: 1, keptPictures: 1 },
      { keptPosts: 1, keptPictures: 3, videoId: 'v1', videoSize: 3e6 },
      { keptPosts: 25, keptPictures: 7 },
      { keptPosts: 1, keptPictures: 0 },
    ];
    syncServer.seed(
      'link',
      states.map((state, i) =>
        linkRow(20 - i, cinema.id, post.address, { title: `№${String(i)}`, ...state }),
      ),
    );
    renderApp(`/links/folders/${cinema.id}`);

    await waitFor(() => {
      expect(linkRows('Ссылки').map((row) => row.replace(/^.*№\d \| /, ''))).toEqual([
        'Threads · 16 фото',
        'Threads · 1 фото',
        'Threads · 3 фото, видео',
        'Threads · 25 постов',
        'Threads',
      ]);
    });
  });

  it('names Telegram, whose posts have pictures or only a text', async () => {
    syncServer.seed('link', [
      linkRow(20, cinema.id, 'https://t.me/kino/7', {
        title: 'Афиша',
        keptPosts: 1,
        keptPictures: 3,
      }),
      linkRow(19, cinema.id, 'https://telegram.me/kino/8', {
        title: 'Слова',
        keptPosts: 1,
        keptPictures: 0,
      }),
    ]);
    renderApp(`/links/folders/${cinema.id}`);

    await waitFor(() => {
      expect(linkRows('Ссылки')).toEqual([
        'telegram · Афиша | Telegram · 3 фото',
        'telegram · Слова | Telegram',
      ]);
    });
  });

  it('names Instagram, not its host, as «Открыть» does (#312)', async () => {
    const address = 'https://www.instagram.com/p/abc/?img_index=2';
    seedKept([{ text: 'Для всей семьи', media: carousel(3) }], { address });
    const { unmount } = renderApp(`/links/folders/${cinema.id}`);
    await waitFor(() => {
      expect(linkRows('Ссылки')).toEqual(['instagram · Зимние мультфильмы | Instagram · 3 фото']);
    });
    unmount();

    renderApp(LINK);
    const open = await screen.findByRole('link', { name: /^Открыть/ });
    expect(open).toHaveTextContent(/Instagram$/);
    expect(open).toHaveAttribute('href', address);
  });
});
