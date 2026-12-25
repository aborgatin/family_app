import { fireEvent, screen, waitFor, within } from '@testing-library/react';
import userEvent, { type UserEvent } from '@testing-library/user-event';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { MEGABYTE } from '@/test/deviceVideos';
import { anna, sessionHandler } from '@/test/fixtures';
import { folderRow, keepsArticles, linkRow, linkRows } from '@/test/links';
import { videoFile, videosServer } from '@/test/linkVideos';
import { findNavBarButton, navBarButton } from '@/test/navBar';
import { renderApp } from '@/test/renderApp';
import { server } from '@/test/server';
import { reconnect, syncServer } from '@/test/syncServer';

// Kept videos of Links (spec #235, ticket #267): uploading one as a new Link, playing it on
// the Link's screen, deleting it. Playing for real: the screenshot `link-video`.

const cinema = folderRow(1, 'Кино');
const film = linkRow(1, cinema.id, 'https://youtu.be/film', { title: 'Дюна' });
const kept = { ...film, videoId: 'v1', videoSize: 48 * MEGABYTE };
/** A video from the phone: no address, no title. */
const party = { ...linkRow(2, cinema.id, ''), address: null, videoId: 'v2', videoSize: 3e6 };

beforeEach(() => {
  document.cookie = 'XSRF-TOKEN=token-from-server';
  server.use(sessionHandler({ bootstrapRequired: false, member: anna }).handler);
  syncServer.seed('folder', [cinema]);
});
afterEach(() => {
  vi.unstubAllGlobals();
});

const player = () => screen.findByLabelText('Дюна', { selector: 'video' });

/** The one upload that has begun. */
async function begun(videos: ReturnType<typeof videosServer>, number = 1) {
  await waitFor(() => {
    expect(videos.uploads).toHaveLength(number);
  });
  const upload = videos.uploads[number - 1];
  if (upload === undefined) throw new Error('unreachable');
  return upload;
}

describe('A video saved as a new Link', () => {
  /** «Новая ссылка» with a video chosen. */
  async function openWithVideo(user: UserEvent, file = videoFile()) {
    await screen.findByText('В этой папке пока нет ссылок');
    await user.click(navBarButton('Новая ссылка'));
    const sheet = await screen.findByRole('dialog', { name: 'Новая ссылка' });
    await user.upload(within(sheet).getByLabelText('Видео с телефона'), file);
    return sheet;
  }

  it('needs no address: it goes into the Folder with its title and note', async () => {
    const videos = videosServer();
    const user = userEvent.setup();
    renderApp(`/links/folders/${cinema.id}`);
    const sheet = await openWithVideo(user);
    expect(within(sheet).queryByRole('textbox', { name: 'Адрес' })).not.toBeInTheDocument();
    await user.type(within(sheet).getByRole('textbox', { name: 'Название' }), ' Утренник ');
    await user.click(within(sheet).getByRole('button', { name: 'Готово' }));

    const upload = await begun(videos);
    expect(upload.fields).toEqual({
      linkId: expect.stringMatching(/^[0-9a-f-]{36}$/) as string,
      folderId: cinema.id,
      title: 'Утренник',
      file: 'IMG_0001.MOV',
    });
    upload.progress(0.42);
    const bar = await within(sheet).findByRole('progressbar', { name: 'Загружаем видео' });
    await waitFor(() => {
      expect(bar).toHaveAttribute('aria-valuenow', '42');
    });
    expect(within(sheet).getByRole('button', { name: 'Готово' })).toBeDisabled();
    upload.finish();

    await waitFor(() => {
      expect(linkRows('Ссылки')).toEqual(['phone · Утренник | С телефона · видео']);
    });
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument();
  });

  it('shows a refusal in the sheet, and can be given up for an address', async () => {
    const videos = videosServer();
    const user = userEvent.setup();
    renderApp(`/links/folders/${cinema.id}`);
    const sheet = await openWithVideo(user);
    await user.click(within(sheet).getByRole('button', { name: 'Готово' }));
    (await begun(videos)).refuse(413, 'link.video_too_large', { maxBytes: 1024 * MEGABYTE });
    expect(
      await within(sheet).findByText('Видео слишком большое: можно до 1 ГБ'),
    ).toBeInTheDocument();

    await user.click(within(sheet).getByRole('button', { name: 'Без видео' }));
    await user.type(within(sheet).getByRole('textbox', { name: 'Адрес' }), 'https://example.com');
    await user.click(within(sheet).getByRole('button', { name: 'Готово' }));

    await waitFor(() => {
      expect(linkRows('Ссылки')).toEqual(['web · https://example.com | example.com']);
    });
  });

  it.each([
    ['is too large', 'x'.repeat(21), 'Видео слишком большое: можно до 0,1 МБ'],
    [
      'is no video',
      'RIFF1234AVI ',
      'Подойдёт только видео MP4 или MOV, как снимает iPhone (H.264 или HEVC)',
    ],
  ])('is refused before it is sent when it %s', async (_, content, message) => {
    const videos = videosServer({ maxBytes: 20 });
    const user = userEvent.setup();
    renderApp(`/links/folders/${cinema.id}`);
    const sheet = await openWithVideo(user, new File([content], 'a.mp4', { type: 'video/mp4' }));

    await user.click(within(sheet).getByRole('button', { name: 'Готово' }));

    expect(await within(sheet).findByText(message)).toBeInTheDocument();
    expect(videos.uploads).toEqual([]);
  });

  it('needs a connection, also halfway', async () => {
    const videos = videosServer();
    const user = userEvent.setup();
    renderApp(`/links/folders/${cinema.id}`);
    const sheet = await openWithVideo(user);
    const done = within(sheet).getByRole('button', { name: 'Готово' });
    await user.click(done);
    (await begun(videos)).lose();
    const message = 'Чтобы загрузить видео, нужен интернет';
    expect(await within(sheet).findByText(message)).toBeInTheDocument();

    // Another try, whose message is its own: the first one's goes as it begins.
    await user.click(done);
    const second = await begun(videos, 2);
    expect(within(sheet).queryByText(message)).not.toBeInTheDocument();
    second.lose();
    expect(await within(sheet).findByText(message)).toBeInTheDocument();

    syncServer.goOffline();
    await user.click(done);

    expect(await within(sheet).findByText(message)).toBeInTheDocument();
    expect(videos.uploads).toHaveLength(2);
  });

  it('is not saved when the sheet is closed halfway', async () => {
    const videos = videosServer();
    const user = userEvent.setup();
    renderApp(`/links/folders/${cinema.id}`);
    const sheet = await openWithVideo(user);
    await user.click(within(sheet).getByRole('button', { name: 'Готово' }));
    const upload = await begun(videos);

    await user.click(within(sheet).getByRole('button', { name: 'Отмена' }));

    await waitFor(() => {
      expect(screen.queryByRole('dialog')).not.toBeInTheDocument();
    });
    expect(upload.aborted).toBe(true);
  });
});

describe('A Link without a video', () => {
  it('offers to add none by hand', async () => {
    syncServer.seed('link', [film]);
    renderApp(`/links/${film.id}`);

    expect(await screen.findByRole('button', { name: 'Удалить ссылку' })).toBeInTheDocument();
    expect(screen.queryByLabelText(/видео/i)).not.toBeInTheDocument();
    expect(screen.queryByText(/видео/i)).not.toBeInTheDocument();
  });
});

describe('A Link with a video', () => {
  it('plays it on its screen, which says its size', async () => {
    syncServer.seed('link', [kept]);
    renderApp(`/links/${film.id}`);

    expect(await player()).toHaveAttribute('src', '/api/links/videos/v1');
    expect(screen.getByText('48 МБ')).toBeInTheDocument();
    expect(screen.getByRole('link', { name: /^Открыть/ })).toHaveAttribute('href', film.address);
  });

  it('says so on its row and is found by its name «Видео»', async () => {
    syncServer.seed('link', [kept, party]);
    const user = userEvent.setup();
    const app = renderApp(`/links/folders/${cinema.id}`);
    await waitFor(() => {
      expect(linkRows('Ссылки')).toEqual([
        'phone · Видео | С телефона · видео',
        'youtube · Дюна | youtu.be · видео',
      ]);
    });

    await app.router.navigate('/links');
    await user.type(await screen.findByRole('searchbox', { name: 'Поиск' }), 'виде');

    await waitFor(() => {
      expect(linkRows('Найдено')).toEqual(['phone · Видео | Кино · С телефона · видео']);
    });
  });

  it('says playing needs a connection while there is none, and plays once it is back', async () => {
    const videos = videosServer();
    keepsArticles();
    syncServer.seed('link', [kept]);
    renderApp(`/links/${film.id}`);
    const before = await player();
    // What the screen asks when it opens is answered: a later answer would bring the player back.
    await findNavBarButton('Ещё');

    syncServer.goOffline();
    fireEvent.error(before);

    expect(await screen.findByText('Чтобы посмотреть видео, нужен интернет')).toBeInTheDocument();
    expect(screen.queryByLabelText('Дюна', { selector: 'video' })).not.toBeInTheDocument();
    expect(screen.getByRole('textbox', { name: 'Название' })).toHaveValue('Дюна');
    expect(videos.reads).toEqual([]);

    reconnect();
    expect(await player()).toBeInTheDocument();
  });

  it('whose file is gone says it is unavailable; the Link stays', async () => {
    const videos = videosServer();
    videos.loseVideos();
    syncServer.seed('link', [kept]);
    const user = userEvent.setup();
    renderApp(`/links/${film.id}`);

    fireEvent.error(await player());

    expect(await screen.findByText('Видео недоступно')).toBeInTheDocument();
    // Asked for one byte, not for the file.
    expect(videos.reads).toEqual(['v1 bytes=0-0']);
    expect(screen.getByRole('link', { name: /^Открыть/ })).toBeInTheDocument();
    await user.click(screen.getByRole('button', { name: 'Попробовать ещё раз' }));
    expect(await player()).toBeInTheDocument();
  });

  it('that this browser can’t show says so', async () => {
    videosServer();
    syncServer.seed('link', [kept]);
    renderApp(`/links/${film.id}`);

    fireEvent.error(await player());

    expect(await screen.findByText(/Этот браузер не умеет показывать/)).toBeInTheDocument();
  });

  it('loses only the video with «Удалить видео», which asks', async () => {
    syncServer.seed('link', [kept]);
    const user = userEvent.setup();
    renderApp(`/links/${film.id}`);

    await user.click(await screen.findByRole('button', { name: 'Удалить видео' }));
    const question = await screen.findByRole('dialog', { name: 'Удалить видео?' });
    expect(syncServer.operations('link')).toEqual([]);
    await user.click(within(question).getByRole('button', { name: 'Удалить' }));

    await waitFor(() => {
      expect(screen.queryByRole('button', { name: 'Удалить видео' })).not.toBeInTheDocument();
    });
    expect(screen.queryByLabelText('Дюна', { selector: 'video' })).not.toBeInTheDocument();
    expect(screen.getByRole('heading', { level: 1, name: 'Дюна' })).toBeInTheDocument();
    await waitFor(() => {
      expect(syncServer.operations('link')).toMatchObject([
        { op: 'upsert', id: film.id, fields: { videoId: null } },
      ]);
    });
    expect(Object.keys(syncServer.operations('link')[0]?.fields ?? {})).toEqual(['videoId']);
  });

  it('from the phone has a source but no address, and only the Link itself to delete', async () => {
    syncServer.seed('link', [party]);
    renderApp(`/links/${party.id}`);

    expect(await screen.findByRole('heading', { level: 1, name: 'Видео' })).toBeInTheDocument();
    expect(screen.getByText('С телефона')).toBeInTheDocument();
    expect(screen.queryByRole('link', { name: /^Открыть/ })).not.toBeInTheDocument();
    expect(screen.queryByRole('textbox', { name: 'Адрес' })).not.toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Удалить видео' })).not.toBeInTheDocument();
    expect(screen.getByRole('button', { name: 'Удалить ссылку' })).toBeInTheDocument();
  });
});
