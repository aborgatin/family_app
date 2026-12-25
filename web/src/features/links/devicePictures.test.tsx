import { act, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { http, HttpResponse } from 'msw';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { reportServerReachable } from '@/shared/api/serverReachable';
import { wipeLocalStore } from '@/shared/sync/localStore';
import { anna, boris, sessionHandler } from '@/test/fixtures';
import { pass } from '@/test/fakeTime';
import { folderRow, seedKeptPage, keptPicture, linkRow } from '@/test/links';
import { confirmDelete } from '@/test/listMenu';
import { pickFromMoreMenu } from '@/test/navBar';
import { keepAway } from '@/test/nearWindow';
import { layOutStrips, scrollStrip } from '@/test/pictureStrip';
import { keptPostPictures, picturesIn, postPicturesServer } from '@/test/postPictures';
import { renderApp } from '@/test/renderApp';
import { server } from '@/test/server';
import { announceChanges, reconnect, syncServer } from '@/test/syncServer';
import { layOutLines } from '@/test/textLines';

// The pictures of Kept pages on this device (spec #305, ticket #311): kept once seen, shown without a
// connection, and gone with their Link or their Member.

const cinema = folderRow(1, 'Кино');
const post = linkRow(1, cinema.id, 'https://www.threads.com/@anna.kino/post/abc', {
  pageTitle: 'Зимние мультфильмы',
});
const LINK = `/links/${post.id}`;

beforeEach(() => {
  document.cookie = 'XSRF-TOKEN=token-from-server';
  server.use(sessionHandler({ bootstrapRequired: false, member: anna }).handler);
  syncServer.seed('folder', [cinema]);
  layOutLines(40);
  layOutStrips();
});
afterEach(() => {
  vi.useRealTimers();
  vi.restoreAllMocks();
  vi.unstubAllGlobals();
});

/** The Link with a post of these pictures. */
function seedPost(...pictureIds: string[]) {
  return seedKeptPage(post, 'anna.kino', [
    { text: 'Для всей семьи', media: pictureIds.map((id) => keptPicture(id)) },
  ]);
}
const strip = () => screen.findByRole('group', { name: 'Фотографии' });
/** Waits until exactly these pictures are on show in the strip. */
async function shown(...pictureIds: string[]) {
  await waitFor(async () => {
    expect(await picturesIn(await strip())).toEqual(pictureIds);
  });
}

describe('A picture of a post', () => {
  it('seen once shows after a restart without a connection', async () => {
    const pictures = postPicturesServer();
    seedPost('p1');
    const app = renderApp(LINK);
    await shown('p1');
    expect(keptPostPictures()).toEqual(['p1']);
    app.unmount();

    renderApp(LINK, { offline: true });

    await shown('p1');
    expect(pictures.requests).toEqual(['p1']);
  });

  it('not seen yet says so without a connection, and appears by itself with it', async () => {
    postPicturesServer();
    seedPost('p1', 'p2', 'p3', 'p4');
    const app = renderApp(LINK);
    await shown('p1', 'p2');
    app.unmount();
    renderApp(LINK, { offline: true });
    await shown('p1', 'p2');

    act(() => {
      scrollStrip(screen.getByRole('group', { name: 'Фотографии' }), 2);
    });

    const third = await screen.findByRole('group', { name: 'Фото 3 из 4' });
    expect(third).toHaveTextContent('Фото появится, когда будет интернет');
    await shown('p1', 'p2');
    reconnect();
    await shown('p1', 'p2', 'p3', 'p4');
    expect(screen.queryByText('Фото появится, когда будет интернет')).not.toBeInTheDocument();
  });

  it('is asked for only when it is about to be seen', async () => {
    const pictures = postPicturesServer();
    seedPost('p1', 'p2', 'p3', 'p4');
    renderApp(LINK);

    await shown('p1', 'p2');

    expect([...pictures.requests].sort()).toEqual(['p1', 'p2']); // Asked for at once.
    expect(keptPostPictures()).toEqual(['p1', 'p2']);
  });

  it('far down the reading screen is asked for once the Member comes near it', async () => {
    const pictures = postPicturesServer();
    const comeNear = keepAway();
    seedPost('p1');
    renderApp(`${LINK}/read`);
    await strip();
    expect(pictures.requests).toEqual([]);

    comeNear();

    await shown('p1');
  });

  it.each([
    ['the server is only being updated', 502],
    ['the session has ended', 401],
  ])('still comes when %s', async (_, status) => {
    const pictures = postPicturesServer();
    pictures.failWith(status);
    seedPost('p1');
    renderApp(LINK);
    expect(await screen.findByText('Фото появится, когда будет интернет')).toBeInTheDocument();
    pictures.work();

    reconnect();
    act(() => {
      reportServerReachable(false);
      reportServerReachable(true);
    });

    await shown('p1');
  });

  it('is tried again with those beside it after 5 seconds, however many wait', async () => {
    vi.useFakeTimers({ toFake: ['setTimeout', 'clearTimeout'], shouldAdvanceTime: true });
    const pictures = postPicturesServer();
    pictures.failWith(502);
    seedPost('p1', 'p2', 'p3');
    renderApp(LINK);
    await screen.findAllByText('Фото появится, когда будет интернет');
    act(() => {
      scrollStrip(screen.getByRole('group', { name: 'Фотографии' }), 1);
    });
    await waitFor(() => {
      expect(screen.getAllByText('Фото появится, когда будет интернет')).toHaveLength(3);
    });
    pictures.work();

    await pass(5_000);

    await shown('p1', 'p2', 'p3');
  });

  it('the server doesn’t have says so', async () => {
    postPicturesServer().failWith(404);
    seedPost('p1');
    renderApp(LINK);

    expect(await screen.findByRole('group', { name: 'Фото' })).toHaveTextContent('Фото недоступно');
    expect(keptPostPictures()).toEqual([]);
  });

  it.each([
    ['there is no store for files', () => vi.stubGlobal('caches', undefined)],
    [
      'the store refuses',
      () => vi.stubGlobal('caches', { open: () => Promise.reject(new Error('refused')) }),
    ],
  ])('shows with a connection when %s', async (_, takeStore) => {
    const pictures = postPicturesServer();
    takeStore();
    seedPost('p1');
    renderApp(LINK);

    await shown('p1');
    expect(pictures.requests).toEqual(['p1']);
  });
});

describe('The pictures kept on the device', () => {
  /** The Link's pictures seen, then another screen. */
  async function seePictures() {
    const pictures = postPicturesServer();
    const page = seedPost('p1', 'p2');
    const app = renderApp(LINK);
    await shown('p1', 'p2');
    await app.router.navigate('/settings');
    return { app, page, pictures };
  }

  it.each<[string, (pageId: string) => void]>([
    [
      'its Link is deleted',
      () => {
        syncServer.change('link', post.id, 'deleted');
      },
    ],
    [
      'the other Member hides it in a Private Folder',
      (pageId) => {
        syncServer.change('link', post.id, 'hidden');
        syncServer.change('kept_page', pageId, 'hidden');
      },
    ],
    [
      'the Kept page is deleted',
      (pageId) => {
        syncServer.change('kept_page', pageId, 'deleted');
      },
    ],
  ])('go when %s, on any screen', async (_, goes) => {
    const { page } = await seePictures();
    expect(keptPostPictures()).toEqual(['p1', 'p2']);

    goes(page.id);
    reconnect();

    await waitFor(() => {
      expect(keptPostPictures()).toEqual([]);
    });
  });

  it('go one by one, as the Kept page is got again', async () => {
    const { page } = await seePictures();

    syncServer.change('kept_page', page.id, {
      parts: [{ kind: 'POST', text: '', media: [keptPicture('p2'), keptPicture('p5')] }],
    });
    reconnect();

    await waitFor(() => {
      expect(keptPostPictures()).toEqual(['p2']);
    });
  });

  it('go as the post is deleted here, and stay gone while that is unsent', async () => {
    const pictures = postPicturesServer();
    const page = seedPost('p1', 'p2');
    const user = userEvent.setup();
    renderApp(LINK);
    await shown('p1', 'p2');
    // A pull is on its way that has the page once more, from before it was deleted here.
    const release = syncServer.holdPulls();
    const pulls = syncServer.pulls.length;
    syncServer.change('kept_page', page.id, { author: 'anna.kino.new' });
    syncServer.change('link', post.id, { note: 'Для похода' });
    await announceChanges();
    await waitFor(() => {
      expect(syncServer.pulls.length).toBeGreaterThan(pulls);
    });
    server.use(http.post('/api/sync/push', () => HttpResponse.error()));

    await pickFromMoreMenu(user, 'Удалить сохранённое');
    await confirmDelete(user);

    await waitFor(() => {
      expect(keptPostPictures()).toEqual([]);
    });
    release();
    expect(await screen.findByDisplayValue('Для похода')).toBeInTheDocument();
    expect(screen.queryByRole('group', { name: 'Фотографии' })).not.toBeInTheDocument();
    expect(keptPostPictures()).toEqual([]);
    expect([...pictures.requests].sort()).toEqual(['p1', 'p2']); // Asked for at once, each once.
  });

  it('are none of one that arrives when the post on show was got again without it', async () => {
    const pictures = postPicturesServer();
    const release = pictures.hold();
    const page = seedPost('p1');
    renderApp(LINK);
    await waitFor(() => {
      expect(pictures.requests).toEqual(['p1']);
    });

    syncServer.change('kept_page', page.id, {
      parts: [{ kind: 'POST', text: 'Новый', media: [keptPicture('p5')] }],
    });
    reconnect();
    await screen.findByText('Новый');
    release();

    await shown('p5');
    await waitFor(() => {
      expect(keptPostPictures()).toContain('p5');
    });
    expect(keptPostPictures()).toEqual(['p5']);
  });

  it('stay until a pull has said which Links there are', async () => {
    const { app, pictures } = await seePictures();
    app.unmount();
    await wipeLocalStore();
    const release = syncServer.holdPulls();
    const again = renderApp('/settings');
    await screen.findByRole('heading', { level: 1, name: 'Настройки' });
    expect(keptPostPictures()).toEqual(['p1', 'p2']);

    release();
    await again.router.navigate(LINK);

    await shown('p1', 'p2');
    // From the device still, not asked for again.
    expect([...pictures.requests].sort()).toEqual(['p1', 'p2']);
  });

  it('go on logout', async () => {
    server.use(http.post('/api/auth/logout', () => new HttpResponse(null, { status: 204 })));
    const { app } = await seePictures();
    const user = userEvent.setup();

    await app.router.navigate('/settings/profile');
    await user.click(await screen.findByRole('button', { name: 'Выйти' }));
    await user.click(
      within(await screen.findByRole('dialog')).getByRole('button', { name: 'Выйти' }),
    );

    await screen.findByRole('button', { name: 'Войти' });
    expect(keptPostPictures()).toEqual([]);
  });

  it('go when another Member logs in on this device', async () => {
    const { app } = await seePictures();
    app.unmount();
    // Boris sees the Link too, yet nothing of Anna's stays.
    server.use(sessionHandler({ bootstrapRequired: false, member: boris }).handler);

    renderApp('/settings');

    await screen.findByRole('heading', { level: 1, name: 'Настройки' });
    expect(keptPostPictures()).toEqual([]);
  });

  it('are none of one that arrives when its Link is gone', async () => {
    const pictures = postPicturesServer();
    const release = pictures.hold();
    seedPost('p1');
    renderApp(LINK);
    await waitFor(() => {
      expect(pictures.requests).toEqual(['p1']);
    });

    syncServer.change('link', post.id, 'deleted');
    reconnect();
    await screen.findByText('Такой ссылки нет');
    release();

    // Nothing on the screen tells that it has arrived.
    await new Promise((resolve) => setTimeout(resolve, 100));
    expect(keptPostPictures()).toEqual([]);
  });
});
