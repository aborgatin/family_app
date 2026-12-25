import { screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { http, HttpResponse } from 'msw';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { isAfter } from '@/test/dom';
import { anna, sessionHandler } from '@/test/fixtures';
import { folderRow, keptPicture, linkRow, seedKeptPage, type KeptPostSeed } from '@/test/links';
import { downloaderServer } from '@/test/linkVideos';
import { pickFromMoreMenu } from '@/test/navBar';
import { layOutStrips } from '@/test/pictureStrip';
import { picturesIn, postPicturesServer } from '@/test/postPictures';
import { renderApp } from '@/test/renderApp';
import { server } from '@/test/server';
import { syncServer } from '@/test/syncServer';
import { layOutLines } from '@/test/textLines';

// The one video of a Kept page that the Link has (spec #305, ticket #314): on top of the Link's
// screen, and at its post on the reading screen. Playing for real: the screenshot
// `link-post-video-reading`.

const cinema = folderRow(1, 'Кино');
const post = linkRow(1, cinema.id, 'https://www.threads.com/@olga.hike/post/abc', {
  pageTitle: 'Аптечка в поход',
});
const LINK = `/links/${post.id}`;
const READING = `${LINK}/read`;
const KEPT = { videoId: 'v1', videoSize: 3e6 };

let pictures: ReturnType<typeof postPicturesServer>;

beforeEach(() => {
  document.cookie = 'XSRF-TOKEN=token-from-server';
  server.use(sessionHandler({ bootstrapRequired: false, member: anna }).handler);
  syncServer.seed('folder', [cinema]);
  layOutLines(40);
  layOutStrips();
  pictures = postPicturesServer();
});
afterEach(() => {
  vi.restoreAllMocks();
});

function seedKept(posts: KeptPostSeed[], link: Record<string, unknown> = {}) {
  seedKeptPage(post, 'olga.hike', posts, link);
}
/** The video the Link has, or may have, by its cover; and another one. */
const linkVideo = { ...keptPicture('cover', { kind: 'VIDEO' }), linkVideo: true };
const otherVideo = keptPicture('other', { kind: 'VIDEO' });

/** A server without a downloader, which gets a Threads video itself: the Links asked for. */
function serverAlone(): string[] {
  const { asked } = downloaderServer();
  server.use(
    http.get('/api/links/videos', () => HttpResponse.json({ maxBytes: 5e8, downloads: false })),
  );
  return asked;
}

const players = () => screen.queryAllByLabelText('Аптечка в поход', { selector: 'video' });
const strips = () => screen.queryAllByRole('group', { name: 'Фотографии' });
const covers = () => screen.queryAllByRole('link', { name: /^Видео/ });
/** Waits until exactly these videos show, by the ids of their covers. */
async function coversShown(...pictureIds: string[]) {
  await waitFor(async () => {
    expect(await Promise.all(covers().map(picturesIn))).toEqual(pictureIds.map((id) => [id]));
  });
}

describe('The reading screen', () => {
  it('plays the Link’s video at its own post, in place of its cover', async () => {
    seedKept(
      [
        'Начало',
        { text: 'Пластыри', media: [linkVideo] },
        { text: 'Градусник', media: [otherVideo] },
      ],
      KEPT,
    );
    renderApp(READING);

    await waitFor(() => {
      expect(players()).toHaveLength(1);
    });
    const [player] = players();
    if (player === undefined) throw new Error('unreachable');
    expect(player).toHaveAttribute('src', '/api/links/videos/v1');
    expect(isAfter(player, screen.getByText('Пластыри'))).toBe(true);
    expect(isAfter(screen.getByText('Градусник'), player)).toBe(true);
    // The other one stays a cover that opens the source.
    await coversShown('other');
  });

  it('has the video in its place among the pictures of its post', async () => {
    seedKept(
      [{ text: 'Пластыри', media: [keptPicture('p1'), linkVideo, keptPicture('p2')] }],
      KEPT,
    );
    renderApp(READING);

    await waitFor(() => {
      expect(players()).toHaveLength(1);
    });
    expect(strips()).toHaveLength(1);
    const [strip] = strips();
    if (strip === undefined) throw new Error('unreachable');
    const [first, last] = within(strip).getAllByRole('button', { name: /^Фото [13] из 3$/ });
    const [player] = players();
    if (first === undefined || last === undefined || player === undefined) {
      throw new Error('unreachable');
    }
    expect(isAfter(player, first)).toBe(true);
    expect(isAfter(last, player)).toBe(true);
    expect(covers()).toEqual([]);
    await waitFor(async () => {
      expect(await picturesIn(strip)).toEqual(['p1']);
    });
    // The player shows no cover, so none is read.
    expect(pictures.requests).toEqual(['p1']);
  });

  it.each([
    ['is still being got', { videoState: 'DOWNLOADING' }],
    ['was deleted', {}],
  ])('shows the cover while the video %s', async (_, link) => {
    seedKept([{ text: 'Пластыри', media: [linkVideo] }], link);
    renderApp(READING);

    await screen.findByText('Пластыри');
    await coversShown('cover');
    expect(players()).toEqual([]);
  });
});

describe('The screen of a Link', () => {
  it('plays the video on top wherever in the thread it belongs', async () => {
    seedKept(['Начало', { text: 'Пластыри', media: [linkVideo] }], KEPT);
    renderApp(LINK);

    await waitFor(() => {
      expect(players()).toHaveLength(1);
    });
    const [player] = players();
    expect(player && isAfter(await screen.findByText('Начало'), player)).toBe(true);
    expect(strips()).toEqual([]);
  });

  it('doesn’t show the cover of the video that plays there', async () => {
    seedKept([{ text: 'Начало', media: [linkVideo] }], KEPT);
    renderApp(LINK);

    await screen.findByText('Начало');
    await waitFor(() => {
      expect(players()).toHaveLength(1);
    });
    expect(strips()).toEqual([]);
    expect(covers()).toEqual([]);
  });

  it('shows the pictures and further videos of its post', async () => {
    seedKept([{ text: 'Начало', media: [keptPicture('p1'), linkVideo, otherVideo] }], KEPT);
    renderApp(LINK);

    expect(await screen.findByRole('button', { name: 'Фото 1 из 2' })).toBeInTheDocument();
    await coversShown('other');
  });

  it('shows the cover until the video is kept', async () => {
    seedKept([{ text: 'Начало', media: [linkVideo] }], { videoState: 'DOWNLOADING' });
    serverAlone();
    renderApp(LINK);

    await screen.findByText('Начало');
    await coversShown('cover');
  });
});

// The server gets these videos itself, so what it says of them shows without a downloader too.
describe('Without a downloader', () => {
  it('says how far a Threads video is, and has it tried again', async () => {
    const user = userEvent.setup();
    const asked = serverAlone();
    seedKept([{ text: 'Начало', media: [linkVideo] }], { videoState: 'FAILED' });
    renderApp(LINK);

    expect(await screen.findByText('Не получилось скачать')).toBeInTheDocument();
    expect(await screen.findByText('Начало')).toBeInTheDocument();
    await coversShown('cover');
    await user.click(screen.getByRole('button', { name: 'Попробовать ещё раз' }));
    await waitFor(() => {
      expect(asked).toEqual([post.id]);
    });
  });

  it.each([
    ['', {}],
    [' while the post is got again', { pageState: 'SAVING' }],
    [' after getting the post again failed', { pageState: 'FAILED' }],
  ])('offers a deleted one again%s', async (_, link) => {
    const user = userEvent.setup();
    const asked = serverAlone();
    seedKept([{ text: 'Начало', media: [linkVideo] }], link);
    renderApp(LINK);

    await screen.findByText('Начало');
    await pickFromMoreMenu(user, 'Скачать');
    await waitFor(() => {
      expect(asked).toEqual([post.id]);
    });
  });

  it.each(['SAVING', 'FAILED'])(
    'offers none of its own while the page is %s',
    async (pageState) => {
      syncServer.seed('link', [{ ...post, pageState }]);
      serverAlone();
      renderApp(LINK);

      await screen.findByRole('link', { name: /^Открыть/ });
      expect(screen.queryByRole('button', { name: 'Ещё' })).not.toBeInTheDocument();
    },
  );
});
