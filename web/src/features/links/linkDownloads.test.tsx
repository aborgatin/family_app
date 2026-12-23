import { screen, waitFor, within } from '@testing-library/react';
import userEvent, { type UserEvent } from '@testing-library/user-event';
import { http } from 'msw';
import { beforeEach, describe, expect, it } from 'vitest';
import { anna, sessionHandler } from '@/test/fixtures';
import { folderRow, linkRow, linkRows } from '@/test/links';
import { downloaderServer } from '@/test/linkVideos';
import { renderApp } from '@/test/renderApp';
import { server } from '@/test/server';
import { reconnect, syncServer } from '@/test/syncServer';

// The downloader's side of a Link (spec #235, ticket #268): what the app shows of the video it gets
// from the Link's source, and asking for it.

const cinema = folderRow(1, 'Кино');
const film = linkRow(1, cinema.id, 'https://youtu.be/film', { title: 'Дюна' });
const FOLDER = `/links/folders/${cinema.id}`;
const LINK = `/links/${film.id}`;
const NEEDS_INTERNET = 'Чтобы скачать видео, нужен интернет';

beforeEach(() => {
  document.cookie = 'XSRF-TOKEN=token-from-server';
  server.use(sessionHandler({ bootstrapRequired: false, member: anna }).handler);
  syncServer.seed('folder', [cinema]);
});

const withState = (videoState: string | null) => ({ ...film, videoState });
const retry = () => screen.findByRole('button', { name: 'Попробовать ещё раз' });
const download = () => screen.findByRole('button', { name: 'Скачать' });

/** The Link's screen is there, with the server's answer whether there is a downloader. */
async function opened() {
  await screen.findByRole('heading', { level: 1, name: 'Дюна' });
}
async function openMenu(user: UserEvent) {
  await user.click(await screen.findByRole('button', { name: 'Ещё' }));
  return screen.findByRole('menu');
}

describe('A Link whose video is being got', () => {
  it('says so, and changes by itself as the server brings it', async () => {
    downloaderServer();
    syncServer.seed('link', [withState('CHECKING')]);
    renderApp(LINK);
    await opened();
    expect(screen.queryByText(/скачиваем|ищем/i)).not.toBeInTheDocument();

    syncServer.change('link', film.id, { videoState: 'DOWNLOADING' });
    reconnect();
    expect(await screen.findByText('Скачиваем видео…')).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Ещё' })).not.toBeInTheDocument();

    syncServer.change('link', film.id, { videoState: null, videoId: 'v1', videoSize: 3e6 });
    reconnect();
    expect(await screen.findByLabelText('Дюна', { selector: 'video' })).toBeInTheDocument();
    expect(screen.queryByText('Скачиваем видео…')).not.toBeInTheDocument();
  });

  it('that failed can be tried again', async () => {
    const downloader = downloaderServer();
    syncServer.seed('link', [withState('FAILED')]);
    const user = userEvent.setup();
    renderApp(LINK);
    expect(await screen.findByText('Не получилось скачать')).toBeInTheDocument();

    await user.click(await retry());

    // Whether there is a video is not known yet, so it doesn't say that it downloads one.
    expect(await screen.findByText('Ищем видео…')).toBeInTheDocument();
    expect(screen.queryByText('Не получилось скачать')).not.toBeInTheDocument();
    expect(downloader.asked).toEqual([film.id]);

    syncServer.change('link', film.id, { videoState: 'NOT_VIDEO' });
    reconnect();
    await waitFor(() => {
      expect(screen.queryByText('Ищем видео…')).not.toBeInTheDocument();
    });
  });

  it('refused to the server says that it comes later, until the computer at home is at it', async () => {
    downloaderServer();
    syncServer.seed('link', [withState('WAITING_FOR_HOME')]);
    renderApp(LINK);

    expect(await screen.findByText('Видео скачается позже')).toBeInTheDocument();
    expect(screen.queryByText('Скачиваем видео…')).not.toBeInTheDocument();
    expect(screen.queryByRole('button', { name: /Скачать|ещё/i })).not.toBeInTheDocument();

    syncServer.change('link', film.id, { videoState: 'DOWNLOADING' });
    reconnect();
    expect(await screen.findByText('Скачиваем видео…')).toBeInTheDocument();
    expect(screen.queryByText('Видео скачается позже')).not.toBeInTheDocument();
  });

  it('longer than ten minutes is downloaded when asked', async () => {
    const downloader = downloaderServer();
    syncServer.seed('link', [withState('LONG')]);
    const user = userEvent.setup();
    renderApp(LINK);
    expect(await screen.findByText('Видео длиннее 10 минут')).toBeInTheDocument();

    await user.click(await download());

    expect(await screen.findByText('Скачиваем видео…')).toBeInTheDocument();
    expect(downloader.asked).toEqual([film.id]);
  });

  it('too large says so, with nothing to try', async () => {
    downloaderServer();
    syncServer.seed('link', [withState('TOO_LARGE')]);
    renderApp(LINK);

    expect(await screen.findByText('Видео слишком большое')).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: /Скачать|ещё/i })).not.toBeInTheDocument();
    // Their own copy can still be put there.
    expect(screen.getByLabelText('Добавить видео')).toBeInTheDocument();
  });

  it('says it in short on its row, but nothing of what is not known to be a video', async () => {
    downloaderServer();
    const states = [
      ...['DOWNLOADING', 'WAITING_FOR_HOME', 'FAILED', 'TOO_LARGE', 'LONG'],
      ...['CHECKING', 'NOT_VIDEO', 'NEW'],
    ];
    syncServer.seed(
      'link',
      states.map((videoState, i) =>
        linkRow(20 - i, cinema.id, 'https://youtu.be/film', { title: videoState, videoState }),
      ),
    );
    renderApp(FOLDER);

    await waitFor(() => {
      expect(linkRows('Ссылки')).toEqual([
        'youtube · DOWNLOADING | youtu.be · скачиваем видео',
        'youtube · WAITING_FOR_HOME | youtu.be · видео скачается позже',
        'youtube · FAILED | youtu.be · видео не скачалось',
        'youtube · TOO_LARGE | youtu.be · видео слишком большое',
        'youtube · LONG | youtu.be · длинное видео',
        'youtube · CHECKING | youtu.be',
        'youtube · NOT_VIDEO | youtu.be',
        'youtube · NEW | youtu.be',
      ]);
    });
  });
});

describe('«Скачать» in «⋯»', () => {
  it('gets the video of a Link saved before, or whose video was deleted', async () => {
    const downloader = downloaderServer();
    // Pulled before the server knew of downloads: the row says nothing of them.
    syncServer.seed('link', [{ ...film, videoState: undefined }]);
    const user = userEvent.setup();
    renderApp(LINK);
    await opened();

    const menu = await openMenu(user);
    await user.click(within(menu).getByRole('menuitem', { name: 'Скачать' }));

    expect(await screen.findByText('Ищем видео…')).toBeInTheDocument();
    expect(downloader.asked).toEqual([film.id]);
    expect(screen.queryByRole('button', { name: 'Ещё' })).not.toBeInTheDocument();
  });

  it('shows the answer at once, not with the next change from elsewhere', async () => {
    downloaderServer();
    syncServer.seed('link', [film]);
    const user = userEvent.setup();
    renderApp(LINK);
    const menu = await openMenu(user);
    const before = syncServer.pulls.length;
    server.use(
      // Sending the Outbox first pulls too: this answer comes after that pull.
      http.post('/api/links/videos/downloads', async () => {
        await waitFor(() => {
          expect(syncServer.pulls.length).toBeGreaterThan(before);
        });
      }),
    );

    await user.click(within(menu).getByRole('menuitem', { name: 'Скачать' }));

    expect(await screen.findByText('Ищем видео…')).toBeInTheDocument();
  });

  it('goes after what was changed here, as the address', async () => {
    const downloader = downloaderServer();
    syncServer.seed('link', [withState('FAILED')]);
    const user = userEvent.setup();
    renderApp(LINK);
    await retry();
    syncServer.goOffline();
    const address = screen.getByRole('textbox', { name: 'Адрес' });
    await user.clear(address);
    await user.type(address, 'https://youtu.be/other{Enter}');
    // The old address failed, not this one.
    await waitFor(() => {
      expect(screen.queryByText('Не получилось скачать')).not.toBeInTheDocument();
    });
    const menu = await openMenu(user);
    // Back, before the app has noticed.
    syncServer.goOnline();
    await user.click(within(menu).getByRole('menuitem', { name: 'Скачать' }));

    await waitFor(() => {
      expect(downloader.asked).toEqual([film.id]);
    });
    expect(downloader.addresses).toEqual(['https://youtu.be/other']);
  });

  it('is not there for a Link the server hasn’t seen yet: it tries that one by itself', async () => {
    downloaderServer();
    syncServer.seed('link', [film]);
    const user = userEvent.setup();
    const app = renderApp(LINK);
    await screen.findByRole('button', { name: 'Ещё' });
    syncServer.goOffline();
    await app.router.navigate(FOLDER);
    await user.click(await screen.findByRole('button', { name: 'Новая ссылка' }));
    const sheet = await screen.findByRole('dialog', { name: 'Новая ссылка' });
    await user.type(within(sheet).getByRole('textbox', { name: 'Адрес' }), 'https://t.me/kino/9');
    await user.click(within(sheet).getByRole('button', { name: 'Готово' }));
    await user.click(await screen.findByRole('link', { name: /kino\/9/ }));

    expect(await screen.findByRole('textbox', { name: 'Адрес' })).toHaveValue(
      'https://t.me/kino/9',
    );
    expect(screen.queryByRole('button', { name: 'Ещё' })).not.toBeInTheDocument();
  });

  it('is not there for a Link with a video, without an address or known to have none', async () => {
    downloaderServer();
    const kept = { ...linkRow(2, cinema.id, 'https://youtu.be/b'), title: 'Б', videoId: 'v' };
    const party = { ...linkRow(3, cinema.id, ''), title: 'В', address: null, videoId: 'v' };
    const page = linkRow(4, cinema.id, 'https://a.example', {
      title: 'Г',
      videoState: 'NOT_VIDEO',
    });
    syncServer.seed('link', [film, kept, party, page]);
    const app = renderApp(LINK);
    expect(await screen.findByRole('button', { name: 'Ещё' })).toBeInTheDocument();

    for (const { id, title } of [kept, party, page]) {
      await app.router.navigate(`/links/${id}`);
      await screen.findByRole('heading', { level: 1, name: title ?? '' });
      expect(screen.queryByRole('button', { name: 'Ещё' })).not.toBeInTheDocument();
    }
  });
});

describe('Without a connection', () => {
  it('shows what was known last, and says that downloading needs one', async () => {
    const downloader = downloaderServer();
    syncServer.seed('link', [withState('FAILED')]);
    const user = userEvent.setup();
    const first = renderApp(LINK);
    await retry();
    first.unmount();

    syncServer.goOffline();
    renderApp(LINK);
    await user.click(await retry());

    expect(await screen.findByRole('alert')).toHaveTextContent(NEEDS_INTERNET);
    expect(screen.getByText('Не получилось скачать')).toBeInTheDocument();
    expect(downloader.asked).toEqual([]);
  });

  it('says it for «Скачать» in «⋯» too', async () => {
    downloaderServer();
    syncServer.seed('link', [film]);
    const user = userEvent.setup();
    renderApp(LINK);
    const menu = await openMenu(user);
    syncServer.goOffline();

    await user.click(within(menu).getByRole('menuitem', { name: 'Скачать' }));

    expect(await screen.findByRole('alert')).toHaveTextContent(NEEDS_INTERNET);
  });
});

describe('Without a downloader', () => {
  it('there are no states and no «Скачать», also when there was one before', async () => {
    downloaderServer();
    syncServer.seed('link', [withState('FAILED'), linkRow(2, cinema.id, 'https://youtu.be/b')]);
    const first = renderApp(LINK);
    await retry();
    first.unmount();

    downloaderServer({ on: false });
    const app = renderApp(LINK);
    await opened();
    await waitFor(() => {
      expect(screen.queryByText('Не получилось скачать')).not.toBeInTheDocument();
    });
    expect(screen.queryByRole('button', { name: 'Ещё' })).not.toBeInTheDocument();

    await app.router.navigate(FOLDER);
    await waitFor(() => {
      expect(linkRows('Ссылки')).toEqual([
        'youtube · https://youtu.be/b | youtu.be',
        'youtube · Дюна | youtu.be',
      ]);
    });
    app.unmount();

    syncServer.goOffline();
    renderApp(FOLDER);
    await screen.findByRole('link', { name: /Дюна/ });
    expect(linkRows('Ссылки')[1]).toBe('youtube · Дюна | youtu.be');
  });
});
