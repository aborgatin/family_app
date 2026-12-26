import { fireEvent, screen, waitFor, within } from '@testing-library/react';
import userEvent, { type UserEvent } from '@testing-library/user-event';
import { http, HttpResponse } from 'msw';
import { beforeEach, describe, expect, it } from 'vitest';
import {
  installWorker,
  keepDeviceCopy,
  keepPiece,
  keptPieces,
  MEGABYTE,
  rangesServer,
} from '@/test/deviceVideos';
import { anna, sessionHandler } from '@/test/fixtures';
import { folderRow, linkRow } from '@/test/links';
import { network } from '@/test/network';
import { renderApp } from '@/test/renderApp';
import { server } from '@/test/server';
import { syncServer } from '@/test/syncServer';

// Where the Device copies show beside the Link's own screen (spec #290): the rows of Links, Settings
// «Видео на устройстве», and the texts that tell them from the Family's video.

const cinema = folderRow(1, 'Кино');
const own = folderRow(2, 'Моё', { visibility: 'PRIVATE' });
const video = (n: number, title: string, folderId: string, megabytes: number) => ({
  ...linkRow(n, folderId, `https://youtu.be/${String(n)}`, { title }),
  videoId: `v${String(n)}`,
  videoSize: megabytes * MEGABYTE,
});
const film = video(1, 'Дюна', cinema.id, 5);
const series = video(2, 'Друзья', cinema.id, 900);
const clip = video(3, 'Аист', cinema.id, 5);
const secret = video(4, 'Подарок', own.id, 3);

beforeEach(() => {
  document.cookie = 'XSRF-TOKEN=token-from-server';
  server.use(sessionHandler({ bootstrapRequired: false, member: anna }).handler);
  syncServer.seed('folder', [cinema, own]);
  syncServer.seed('link', [film, series, clip, secret]);
  installWorker();
});

const button = (name: string) => screen.findByRole('button', { name });

describe('A Link’s row', () => {
  /** Only the row of «Дюна» says that the video is on this device. */
  async function expectOnlyFilmMarked() {
    await waitFor(() => {
      const marked = screen.getAllByRole('link', { name: /на этом устройстве/ });
      expect(marked).toEqual([screen.getByRole('link', { name: /^Дюна, на этом устройстве/ })]);
    });
  }

  it('says that the video is on this device, once all of it is', async () => {
    await keepDeviceCopy('v1', film.videoSize);
    await keepPiece('v2', 0, 9, series.videoSize);
    const app = renderApp(`/links/folders/${cinema.id}`);
    await expectOnlyFilmMarked();
    expect(screen.getByRole('link', { name: /^Дюна/ })).toHaveTextContent('youtu.be · видео');
    app.unmount();

    renderApp('/links?q=дюна', { offline: true });
    await expectOnlyFilmMarked();
  });
});

describe('«Видео на устройстве»', () => {
  const linksRow = () => screen.findByRole('link', { name: /^Видео на устройстве/ });

  /** The rows' names and sizes, top to bottom. */
  async function rows(): Promise<(string | null)[]> {
    const list = await screen.findByRole('region', { name: 'Видео на устройстве' });
    return within(list)
      .queryAllByRole('listitem')
      .map((row) => row.textContent);
  }

  async function rightClick(user: UserEvent, name: string) {
    await user.pointer({ keys: '[MouseRight]', target: await screen.findByText(name) });
  }

  it('is there only with a video on this device, with the size of all', async () => {
    await keepPiece('v2', 0, 9, series.videoSize);
    const app = renderApp('/links');
    await screen.findByRole('heading', { level: 1, name: 'Ссылки' });
    await screen.findByRole('region', { name: 'Папки' });
    expect(screen.queryByRole('link', { name: /^Видео на устройстве/ })).not.toBeInTheDocument();
    app.unmount();

    await keepDeviceCopy('v1', film.videoSize);
    await keepDeviceCopy('v4', secret.videoSize);
    renderApp('/links');

    expect(await linksRow()).toHaveTextContent('8 МБ');
  });

  it('lists them, the largest first, also with no connection, and opens the Link', async () => {
    await keepDeviceCopy('v1', film.videoSize);
    await keepDeviceCopy('v2', series.videoSize);
    await keepDeviceCopy('v3', clip.videoSize);
    const first = renderApp('/links');
    await linksRow();
    first.unmount();
    const user = userEvent.setup();
    const app = renderApp('/links', { offline: true });

    await user.click(await linksRow());

    await waitFor(async () => {
      expect(await rows()).toEqual(['Друзья900 МБ', 'Аист5 МБ', 'Дюна5 МБ']);
    });
    await user.click(screen.getByRole('link', { name: /^Дюна/ }));
    await waitFor(() => {
      expect(app.location()).toBe(`/links/${film.id}`);
    });
  });

  it('takes one off the device at once, and says when none is left', async () => {
    await keepDeviceCopy('v1', film.videoSize);
    await keepDeviceCopy('v4', secret.videoSize);
    const user = userEvent.setup();
    renderApp('/links/videos');

    await rightClick(user, 'Дюна');
    await user.click(await screen.findByRole('menuitem', { name: 'Убрать' }));

    await waitFor(async () => {
      expect(await rows()).toEqual(['Подарок3 МБ']);
    });
    expect(keptPieces()).toEqual({ v4: [0] });
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument();

    await user.click(await button('Изменить'));
    await user.click(await button('Убрать «Подарок»'));

    expect(
      await screen.findByText('Здесь будут видео, сохранённые на это устройство'),
    ).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Убрать все' })).not.toBeInTheDocument();
    expect(syncServer.operations('link')).toEqual([]);
  });

  it('takes all off after asking; what is still being saved goes on', async () => {
    await keepDeviceCopy('v3', clip.videoSize);
    await keepDeviceCopy('v4', secret.videoSize);
    const videos = rangesServer({ v1: film.videoSize });
    const release = videos.holdAfter(1);
    const user = userEvent.setup();
    const app = renderApp(`/links/${film.id}`);
    await user.click(await button('Сохранить на устройство'));
    await waitFor(() => {
      expect(keptPieces().v1).toEqual([0]);
    });
    await app.router.navigate('/links/videos');

    await user.click(await button('Убрать все'));
    const sheet = await screen.findByRole('dialog', { name: 'Убрать все видео с устройства?' });
    expect(sheet).toHaveTextContent('В приложении они останутся.');
    await user.click(within(sheet).getByRole('button', { name: 'Убрать' }));

    await waitFor(() => {
      expect(keptPieces()).toEqual({ v1: [0] });
    });
    release();
    await waitFor(async () => {
      expect(await rows()).toEqual(['Дюна5 МБ']);
    });
  });
});

describe('The texts about a video', () => {
  it.each([
    [film, 'Видео удалится у всей семьи. Сама ссылка останется.'],
    [secret, 'Видео удалится из приложения. Сама ссылка останется.'],
  ])('say for whom it is deleted', async (link, message) => {
    const user = userEvent.setup();
    renderApp(`/links/${link.id}`);

    await user.click(await button('Удалить видео'));

    expect(await screen.findByRole('dialog', { name: 'Удалить видео?' })).toHaveTextContent(
      message,
    );
  });

  const HINT =
    'Чтобы посмотреть видео, нужен интернет. ' +
    'Сохраните его на устройство, и оно будет открываться без связи.';

  it('suggest saving it when there is no connection, also after a damaged copy', async () => {
    await keepDeviceCopy('v1', film.videoSize);
    const app = renderApp(`/links/${film.id}`);
    await screen.findByText('На этом устройстве');
    app.unmount();
    renderApp(`/links/${film.id}`, { offline: true });

    fireEvent.error(await screen.findByLabelText('Дюна', { selector: 'video' }));
    expect(await screen.findByText(HINT)).toBeInTheDocument();
  });

  it('suggest nothing where videos can’t be saved', async () => {
    Reflect.deleteProperty(navigator, 'serviceWorker');
    renderApp(`/links/${film.id}`);
    const player = await screen.findByLabelText('Дюна', { selector: 'video' });
    // A later answer would bring the player back.
    await network.answered();
    network.goOffline();
    fireEvent.error(player);

    expect(await screen.findByText('Чтобы посмотреть видео, нужен интернет')).toBeInTheDocument();
  });

  it('warn on logout that the saved videos go, only when there are any', async () => {
    server.use(http.post('/api/auth/logout', () => new HttpResponse(null, { status: 204 })));
    const user = userEvent.setup();
    const app = renderApp('/settings/profile');
    const ask = async () => {
      await user.click(await button('Выйти'));
      return screen.findByRole('dialog', { name: 'Выйти из аккаунта на этом устройстве?' });
    };
    expect(await ask()).not.toHaveTextContent('Сохранённые');
    app.unmount();
    await keepDeviceCopy('v1', film.videoSize);

    renderApp('/settings/profile');

    const sheet = await ask();
    await waitFor(() => {
      expect(sheet).toHaveTextContent(
        'Сохранённые на устройстве видео удалятся, в приложении они останутся.',
      );
    });
  });
});
