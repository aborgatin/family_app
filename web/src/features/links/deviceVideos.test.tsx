import { fireEvent, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { http, HttpResponse } from 'msw';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { fakeCaches } from '@/test/cacheStorage';
import {
  installWorker,
  keepDeviceCopy,
  keepPiece,
  keptPieces,
  MEGABYTE,
  rangesServer,
  VIDEO_CACHE,
} from '@/test/deviceVideos';
import { anna, boris, sessionHandler } from '@/test/fixtures';
import { folderRow, linkRow } from '@/test/links';
import { renderApp } from '@/test/renderApp';
import { server } from '@/test/server';
import { reconnect, syncServer } from '@/test/syncServer';

// Device copies of Links' videos (spec #290): saving one, playing it, removing it, the queue. Only a
// real iPhone tells whether it plays offline; how the pieces answer a player is in
// shared/files/videoPieces.test.ts and serviceWorker/deviceVideoPlayer.test.ts.

const SIZE = 5 * MEGABYTE;
const cinema = folderRow(1, 'Кино');
const film = {
  ...linkRow(1, cinema.id, 'https://youtu.be/film', { title: 'Дюна' }),
  videoId: 'v1',
  videoSize: SIZE,
};
const series = {
  ...linkRow(2, cinema.id, 'https://youtu.be/series', { title: 'Друзья' }),
  videoId: 'v2',
  videoSize: 3 * MEGABYTE,
};
/** A video from the phone: no address. */
const party = { ...linkRow(3, cinema.id, ''), address: null, videoId: 'v3', videoSize: 100 };

beforeEach(() => {
  document.cookie = 'XSRF-TOKEN=token-from-server';
  server.use(sessionHandler({ bootstrapRequired: false, member: anna }).handler);
  syncServer.seed('folder', [cinema]);
  syncServer.seed('link', [film, series, party]);
  installWorker();
});

afterEach(() => {
  vi.restoreAllMocks();
});

const button = (name: string) => screen.findByRole('button', { name });
const player = (name = 'Дюна') => screen.findByLabelText(name, { selector: 'video' });
const bar = () => screen.findByRole('progressbar', { name: 'Сохраняем на устройство' });
/** Opens another Link and waits for its screen: until then the buttons are the last one's. */
async function goTo(app: ReturnType<typeof renderApp>, link: { id: string }, name: string) {
  await app.router.navigate(`/links/${link.id}`);
  await player(name);
}
const SERVER_URL = '/api/links/videos/v1';
const DEVICE_URL = '/device-videos/v1';

describe('Saving a video on the device', () => {
  it('shows how far it is, and that it is there', async () => {
    const videos = rangesServer({ v1: SIZE });
    const release = videos.holdAfter(1);
    const user = userEvent.setup();
    renderApp(`/links/${film.id}`);

    await user.click(await button('Сохранить на устройство'));

    await waitFor(async () => {
      expect(await bar()).toHaveAttribute('aria-valuenow', '40');
    });
    expect(
      screen.getByText('Не закрывайте приложение, пока видео сохраняется.'),
    ).toBeInTheDocument();
    release();

    expect(await screen.findByText('На этом устройстве')).toBeInTheDocument();
    expect(videos.reads).toEqual(['v1 0', 'v1 2', 'v1 4']);
    expect(screen.queryByRole('progressbar')).not.toBeInTheDocument();
    expect(await button('Удалить видео')).toBeInTheDocument();
  });

  it('goes on while the Member is on other screens', async () => {
    const videos = rangesServer({ v1: SIZE });
    const release = videos.holdAfter(1);
    const user = userEvent.setup();
    const app = renderApp(`/links/${film.id}`);
    await user.click(await button('Сохранить на устройство'));
    await bar();

    await app.router.navigate('/lists');
    release();

    await waitFor(() => {
      expect(keptPieces()).toEqual({ v1: [0, 2, 4] });
    });
  });

  it('cancelled leaves nothing on the device', async () => {
    const videos = rangesServer({ v1: SIZE });
    const release = videos.holdAfter(1);
    const user = userEvent.setup();
    renderApp(`/links/${film.id}`);
    await user.click(await button('Сохранить на устройство'));
    await waitFor(() => {
      expect(keptPieces()).toEqual({ v1: [0] });
    });

    await user.click(await button('Отменить'));

    expect(await button('Сохранить на устройство')).toBeInTheDocument();
    release();
    await waitFor(() => {
      expect(keptPieces()).toEqual({});
    });
  });

  it('that fails says so, and trying again fetches only what is missing', async () => {
    const videos = rangesServer({ v1: SIZE });
    const release = videos.holdAfter(1);
    const user = userEvent.setup();
    renderApp(`/links/${film.id}`);
    await user.click(await button('Сохранить на устройство'));
    await bar();
    videos.failWith(500, 'internal');
    release();

    expect(await screen.findByRole('alert')).toHaveTextContent('Не получилось сохранить');
    videos.work();
    videos.reads.length = 0;
    await user.click(await button('Попробовать ещё раз'));

    expect(await screen.findByText('На этом устройстве')).toBeInTheDocument();
    expect(screen.queryByRole('alert')).not.toBeInTheDocument();
    expect(videos.reads).toEqual(['v1 2', 'v1 4']);
  });

  it('cancelled and asked for again at once is saved whole', async () => {
    const videos = rangesServer({ v1: SIZE });
    const release = videos.holdAfter(1);
    const user = userEvent.setup();
    renderApp(`/links/${film.id}`);
    await user.click(await button('Сохранить на устройство'));
    await waitFor(() => {
      expect(keptPieces()).toEqual({ v1: [0] });
    });
    // Taking the first piece off the device takes a while.
    const cache = await fakeCaches.open(VIDEO_CACHE);
    const forget = cache.delete.bind(cache);
    let forgetNow = () => {};
    vi.spyOn(cache, 'delete').mockImplementationOnce(async (url) => {
      await new Promise<void>((resolve) => {
        forgetNow = resolve;
      });
      return forget(url);
    });

    await user.click(await button('Отменить'));
    release();
    await user.click(await button('Сохранить на устройство'));
    forgetNow();

    expect(await screen.findByText('На этом устройстве')).toBeInTheDocument();
    expect(keptPieces()).toEqual({ v1: [0, 2, 4] });
  });

  it('says «Не получилось» for a device that fails for another reason than room', async () => {
    rangesServer({ v1: SIZE });
    const cache = await fakeCaches.open(VIDEO_CACHE);
    const put = cache.put.bind(cache);
    vi.spyOn(cache, 'put').mockImplementation((url, response) =>
      typeof url === 'string' && url.includes('/v1/2')
        ? Promise.reject(new DOMException('', 'UnknownError'))
        : put(url, response),
    );
    const user = userEvent.setup();
    renderApp(`/links/${film.id}`);

    await user.click(await button('Сохранить на устройство'));

    expect(await screen.findByRole('alert')).toHaveTextContent('Не получилось сохранить');
    expect(keptPieces()).toEqual({ v1: [0] });
  });

  it('is offered for a video from the phone too, which has no «Удалить видео»', async () => {
    rangesServer({ v3: 100 });
    const user = userEvent.setup();
    renderApp(`/links/${party.id}`);

    await user.click(await button('Сохранить на устройство'));

    expect(await button('Убрать с устройства')).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Удалить видео' })).not.toBeInTheDocument();
  });

  it('is not offered where nothing can be kept or played from the device', async () => {
    Reflect.deleteProperty(navigator, 'serviceWorker');
    renderApp(`/links/${film.id}`);

    expect(await player()).toHaveAttribute('src', SERVER_URL);
    expect(await button('Удалить видео')).toBeInTheDocument();
    expect(
      screen.queryByRole('button', { name: 'Сохранить на устройство' }),
    ).not.toBeInTheDocument();
  });
});

describe('A video on the device', () => {
  it('plays from there, also after a restart with no connection', async () => {
    await keepDeviceCopy('v1', SIZE);
    const app = renderApp(`/links/${film.id}`);
    expect(await player()).toHaveAttribute('src', DEVICE_URL);
    app.unmount();

    renderApp(`/links/${film.id}`, { offline: true });

    expect(await player()).toHaveAttribute('src', DEVICE_URL);
    expect(await screen.findByText('На этом устройстве')).toBeInTheDocument();
  });

  it('saved while the Member watches is played only when the Link is opened again', async () => {
    rangesServer({ v1: SIZE });
    const user = userEvent.setup();
    const app = renderApp(`/links/${film.id}`);
    expect(await player()).toHaveAttribute('src', SERVER_URL);
    await user.click(await button('Сохранить на устройство'));
    await screen.findByText('На этом устройстве');

    expect(await player()).toHaveAttribute('src', SERVER_URL);

    await goTo(app, series, 'Друзья');
    await goTo(app, film, 'Дюна');
    expect(await player()).toHaveAttribute('src', DEVICE_URL);
  });

  it('removed and saved again while the Member watches doesn’t take the player’s place', async () => {
    await keepDeviceCopy('v1', SIZE);
    rangesServer({ v1: SIZE });
    const user = userEvent.setup();
    renderApp(`/links/${film.id}`);
    await user.click(await button('Убрать с устройства'));
    await user.click(await button('Сохранить на устройство'));
    await screen.findByText('На этом устройстве');

    expect(await player()).toHaveAttribute('src', SERVER_URL);
  });

  it('stays when the device can’t say at the start what it has', async () => {
    await keepDeviceCopy('v1', SIZE);
    const cache = await fakeCaches.open(VIDEO_CACHE);
    vi.spyOn(cache, 'keys').mockRejectedValueOnce(new DOMException('', 'UnknownError'));
    const app = renderApp('/settings');
    await screen.findByRole('link', { name: /^Видео на устройстве/ });

    await app.router.navigate(`/links/${film.id}`);

    expect(await screen.findByText('На этом устройстве')).toBeInTheDocument();
  });

  it('is removed at once, and is still there for the Family', async () => {
    await keepDeviceCopy('v1', SIZE);
    await keepDeviceCopy('v2', 3 * MEGABYTE);
    const user = userEvent.setup();
    renderApp(`/links/${film.id}`);

    await user.click(await button('Убрать с устройства'));

    expect(await button('Сохранить на устройство')).toBeInTheDocument();
    expect(await player()).toHaveAttribute('src', SERVER_URL);
    expect(keptPieces()).toEqual({ v2: [0] });
    expect(syncServer.operations('link')).toEqual([]);
  });

  it('that is damaged goes, and the video plays from the server', async () => {
    await keepDeviceCopy('v1', SIZE);
    renderApp(`/links/${film.id}`);

    fireEvent.error(await player());

    await waitFor(async () => {
      expect(await player()).toHaveAttribute('src', SERVER_URL);
    });
    expect(await button('Сохранить на устройство')).toBeInTheDocument();
    expect(screen.queryByRole('alert')).not.toBeInTheDocument();
  });

  it('that lost a piece is none: it is offered for saving again', async () => {
    await keepPiece('v1', 0, 2 * MEGABYTE - 1, SIZE);
    renderApp(`/links/${film.id}`);

    expect(await button('Сохранить на устройство')).toBeInTheDocument();
    expect(await player()).toHaveAttribute('src', SERVER_URL);
  });

  it('goes on logout, with what is still being saved', async () => {
    server.use(http.post('/api/auth/logout', () => new HttpResponse(null, { status: 204 })));
    await keepDeviceCopy('v2', 3 * MEGABYTE);
    const videos = rangesServer({ v1: SIZE, v3: 100 });
    const release = videos.holdAfter(1);
    const user = userEvent.setup();
    const app = renderApp(`/links/${film.id}`);
    await user.click(await button('Сохранить на устройство'));
    await bar();
    await goTo(app, party, 'Видео');
    await user.click(await button('Сохранить на устройство'));
    await screen.findByText('В очереди');

    await app.router.navigate('/settings/profile');
    await user.click(await button('Выйти'));
    await user.click(
      within(await screen.findByRole('dialog')).getByRole('button', { name: 'Выйти' }),
    );
    await screen.findByRole('button', { name: 'Войти' });
    release();
    app.unmount();
    renderApp(`/links/${film.id}`);
    expect(await button('Сохранить на устройство')).toBeInTheDocument();
    expect(keptPieces()).toEqual({});
    expect(videos.reads).toEqual(['v1 0', 'v1 2']);
  });

  it('goes, with the queue, when another Member logs in on this device', async () => {
    await keepDeviceCopy('v2', 3 * MEGABYTE);
    const videos = rangesServer({ v1: SIZE });
    const release = videos.holdAfter(1);
    const user = userEvent.setup();
    const app = renderApp(`/links/${film.id}`);
    await user.click(await button('Сохранить на устройство'));
    await waitFor(() => {
      expect(keptPieces()).toEqual({ v1: [0], v2: [0] });
    });
    // Anna's session ended, with no logout.
    app.unmount();
    release();
    videos.reads.length = 0;
    server.use(sessionHandler({ bootstrapRequired: false, member: boris }).handler);

    renderApp(`/links/${film.id}`);

    expect(await button('Сохранить на устройство')).toBeInTheDocument();
    expect(keptPieces()).toEqual({});
    expect(videos.reads).toEqual([]);
  });
});

describe('Several videos to save', () => {
  it('go one after another; a waiting one can be cancelled', async () => {
    const videos = rangesServer({ v1: SIZE, v2: 3 * MEGABYTE, v3: 100 });
    const release = videos.holdAfter(1);
    const user = userEvent.setup();
    const app = renderApp(`/links/${film.id}`);
    await user.click(await button('Сохранить на устройство'));
    await bar();
    await goTo(app, series, 'Друзья');
    await user.click(await button('Сохранить на устройство'));
    expect(await screen.findByText('В очереди')).toBeInTheDocument();
    await goTo(app, party, 'Видео');
    await user.click(await button('Сохранить на устройство'));
    await screen.findByText('В очереди');
    await goTo(app, series, 'Друзья');

    await user.click(await button('Отменить'));
    expect(await button('Сохранить на устройство')).toBeInTheDocument();
    release();

    await waitFor(() => {
      expect(videos.reads).toEqual(['v1 0', 'v1 2', 'v1 4', 'v3 0']);
    });
    await waitFor(() => {
      expect(Object.keys(keptPieces())).toEqual(['v1', 'v3']);
    });
  });

  it('wait for the connection, lost halfway, and go on by themselves', async () => {
    const videos = rangesServer({ v1: SIZE });
    const release = videos.holdAfter(1);
    const user = userEvent.setup();
    renderApp(`/links/${film.id}`);
    await user.click(await button('Сохранить на устройство'));
    await waitFor(() => {
      expect(keptPieces()).toEqual({ v1: [0] });
    });

    syncServer.goOffline();
    release();
    expect(await screen.findByText('Продолжим, когда появится интернет')).toBeInTheDocument();
    expect(await bar()).toBeInTheDocument();
    reconnect();

    expect(await screen.findByText('На этом устройстве')).toBeInTheDocument();
    expect(videos.reads.filter((read) => read === 'v1 0')).toHaveLength(1);
  });

  it('go on as the app is opened again after a part broke off', async () => {
    rangesServer({ v1: SIZE });
    // The server answered, and the phone went to sleep in the middle of the part.
    // (Read all the same: a body left unread upsets the test's network.)
    const breaksOff = async function (this: Response) {
      await this.blob();
      throw new TypeError('Load failed');
    };
    vi.spyOn(Response.prototype, 'arrayBuffer').mockImplementationOnce(breaksOff);
    const user = userEvent.setup();
    renderApp(`/links/${film.id}`);
    await user.click(await button('Сохранить на устройство'));
    expect(await screen.findByText('Продолжим, когда появится интернет')).toBeInTheDocument();

    // Before the sync has brought anything.
    syncServer.holdPulls();
    document.dispatchEvent(new Event('visibilitychange'));

    expect(await screen.findByText('На этом устройстве')).toBeInTheDocument();
  });

  it('wait while the server is being updated', async () => {
    const videos = rangesServer({ v1: SIZE });
    videos.failWith(502, 'unknown');
    const user = userEvent.setup();
    renderApp(`/links/${film.id}`);
    await user.click(await button('Сохранить на устройство'));

    expect(await screen.findByText('Продолжим, когда появится интернет')).toBeInTheDocument();
    expect(screen.queryByRole('alert')).not.toBeInTheDocument();
  });

  it('can be cancelled, and added to, in another tab', async () => {
    const videos = rangesServer({ v1: SIZE, v3: 100 });
    const release = videos.holdAfter(1);
    const user = userEvent.setup();
    renderApp(`/links/${film.id}`);
    await user.click(await button('Сохранить на устройство'));
    await waitFor(() => {
      expect(keptPieces()).toEqual({ v1: [0] });
    });

    const key = 'family-app.videos-to-save';
    localStorage.setItem(key, JSON.stringify([{ videoId: 'v3', size: 100 }]));
    window.dispatchEvent(new StorageEvent('storage', { key }));
    release();

    expect(await button('Сохранить на устройство')).toBeInTheDocument();
    await waitFor(() => {
      expect(keptPieces()).toEqual({ v3: [0] });
    });
  });

  it('are saved by one tab at a time', async () => {
    const videos = rangesServer({ v1: SIZE });
    let otherTabCloses = () => {};
    const locks = {
      request: async (_name: string, _options: LockOptions, hold: () => Promise<void>) => {
        await new Promise<void>((resolve) => {
          otherTabCloses = resolve;
        });
        await hold();
      },
    };
    Object.defineProperty(navigator, 'locks', { configurable: true, value: locks });
    try {
      const user = userEvent.setup();
      renderApp(`/links/${film.id}`);
      await user.click(await button('Сохранить на устройство'));
      expect(await bar()).toBeInTheDocument();
      expect(videos.reads).toEqual([]);

      otherTabCloses();

      expect(await screen.findByText('На этом устройстве')).toBeInTheDocument();
    } finally {
      Reflect.deleteProperty(navigator, 'locks');
    }
  });

  it('can be asked for with no connection', async () => {
    rangesServer({ v1: SIZE });
    const user = userEvent.setup();
    renderApp(`/links/${film.id}`);
    await button('Сохранить на устройство');
    syncServer.goOffline();

    await user.click(await button('Сохранить на устройство'));
    expect(await screen.findByText('Продолжим, когда появится интернет')).toBeInTheDocument();
    reconnect();

    expect(await screen.findByText('На этом устройстве')).toBeInTheDocument();
  });

  it('go on after a restart, also one with no connection, in the same order', async () => {
    const videos = rangesServer({ v1: SIZE, v2: 3 * MEGABYTE });
    const release = videos.holdAfter(1);
    const user = userEvent.setup();
    const first = renderApp(`/links/${film.id}`);
    await user.click(await button('Сохранить на устройство'));
    await waitFor(() => {
      expect(keptPieces()).toEqual({ v1: [0] });
    });
    await goTo(first, series, 'Друзья');
    await user.click(await button('Сохранить на устройство'));
    await screen.findByText('В очереди');
    first.unmount();
    release();
    videos.reads.length = 0;

    renderApp(`/links/${series.id}`, { offline: true });
    expect(await screen.findByText('В очереди')).toBeInTheDocument();
    reconnect();

    expect(await screen.findByText('На этом устройстве')).toBeInTheDocument();
    expect(videos.reads).toEqual(['v1 2', 'v1 4', 'v2 0', 'v2 2']);
    expect(keptPieces()).toEqual({ v1: [0, 2, 4], v2: [0, 2] });
  });

  it('with no room says so, keeps nothing of that video, and goes on with the next', async () => {
    const videos = rangesServer({ v1: SIZE, v3: 100 });
    const release = videos.holdAfter(0);
    const cache = await fakeCaches.open(VIDEO_CACHE);
    const put = cache.put.bind(cache);
    vi.spyOn(cache, 'put').mockImplementation((url, response) =>
      typeof url === 'string' && url.includes('/v1/2')
        ? Promise.reject(new DOMException('', 'QuotaExceededError'))
        : put(url, response),
    );
    const user = userEvent.setup();
    const app = renderApp(`/links/${film.id}`);
    await user.click(await button('Сохранить на устройство'));
    await goTo(app, party, 'Видео');
    await user.click(await button('Сохранить на устройство'));
    await screen.findByText('В очереди');
    release();

    expect(await screen.findByText('На этом устройстве')).toBeInTheDocument();
    expect(keptPieces()).toEqual({ v3: [0] });
    await goTo(app, film, 'Дюна');
    expect(await screen.findByRole('alert')).toHaveTextContent('Не хватило места на устройстве');
    expect(await button('Сохранить на устройство')).toBeInTheDocument();
  });

  it('go on after one the server refuses', async () => {
    const videos = rangesServer({ v3: 100 });
    const release = videos.holdAfter(0);
    const user = userEvent.setup();
    const app = renderApp(`/links/${film.id}`);
    await user.click(await button('Сохранить на устройство'));
    await goTo(app, party, 'Видео');
    await user.click(await button('Сохранить на устройство'));
    release();

    expect(await screen.findByText('На этом устройстве')).toBeInTheDocument();
    await goTo(app, film, 'Дюна');
    expect(await screen.findByRole('alert')).toHaveTextContent('Не получилось сохранить');
  });
});

describe('A video gone for the Member', () => {
  it.each([
    [
      'its video is deleted',
      () => {
        syncServer.change('link', film.id, { videoId: null });
      },
    ],
    [
      'its Link is deleted',
      () => {
        syncServer.change('link', film.id, 'deleted');
      },
    ],
    [
      'the other Member hides it in a Private Folder',
      () => {
        syncServer.change('link', film.id, 'hidden');
      },
    ],
    [
      'its Folder is deleted',
      () => {
        syncServer.change('folder', cinema.id, 'deleted');
      },
    ],
  ])('goes from the device when %s, on any screen', async (_, goes) => {
    await keepDeviceCopy('v1', SIZE);
    const app = renderApp(`/links/${film.id}`);
    await screen.findByText('На этом устройстве');
    await app.router.navigate('/settings');

    goes();
    reconnect();

    await waitFor(() => {
      expect(keptPieces()).toEqual({});
    });
  });

  it('goes from the device when the Member deletes it here', async () => {
    await keepDeviceCopy('v1', SIZE);
    const user = userEvent.setup();
    renderApp(`/links/${film.id}`);
    await screen.findByText('На этом устройстве');

    await user.click(await button('Удалить видео'));
    await user.click(
      within(await screen.findByRole('dialog')).getByRole('button', { name: 'Удалить' }),
    );

    await waitFor(() => {
      expect(keptPieces()).toEqual({});
    });
  });

  it('is no longer saved, nor waited for', async () => {
    const videos = rangesServer({ v1: SIZE, v2: 3 * MEGABYTE });
    const release = videos.holdAfter(1);
    const user = userEvent.setup();
    const app = renderApp(`/links/${film.id}`);
    await user.click(await button('Сохранить на устройство'));
    await waitFor(() => {
      expect(keptPieces()).toEqual({ v1: [0] });
    });
    await goTo(app, series, 'Друзья');
    await user.click(await button('Сохранить на устройство'));
    await screen.findByText('В очереди');

    syncServer.change('folder', cinema.id, 'deleted');
    reconnect();

    await waitFor(() => {
      expect(keptPieces()).toEqual({});
    });
    release();
    expect(await screen.findByText('Такой ссылки нет')).toBeInTheDocument();
    expect(videos.reads.filter((read) => read.startsWith('v2'))).toEqual([]);
  });

  it('is kept until a pull has said which Links there are', async () => {
    await keepDeviceCopy('v1', SIZE);
    const release = syncServer.holdPulls();
    const app = renderApp('/settings');
    await screen.findByRole('heading', { level: 1, name: 'Настройки' });
    expect(keptPieces()).toEqual({ v1: [0] });

    release();
    await app.router.navigate(`/links/${film.id}`);
    expect(await screen.findByText('На этом устройстве')).toBeInTheDocument();
  });
});
