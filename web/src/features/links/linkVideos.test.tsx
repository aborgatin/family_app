import { fireEvent, screen, waitFor, within } from '@testing-library/react';
import userEvent, { type UserEvent } from '@testing-library/user-event';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { MEGABYTE } from '@/test/deviceVideos';
import { anna, sessionHandler } from '@/test/fixtures';
import { folderRow, linkRow, linkRows } from '@/test/links';
import { videoFile, videosServer } from '@/test/linkVideos';
import { navBarButton } from '@/test/navBar';
import { renderApp } from '@/test/renderApp';
import { server } from '@/test/server';
import { reconnect, syncServer } from '@/test/syncServer';

// Kept videos of Links (spec #235, ticket #267): uploading one onto a Link or as a new Link,
// playing it on the Link's screen, deleting it. Playing for real: the screenshot `link-video`.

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
const addVideo = () => screen.findByLabelText('Добавить видео');

async function chooseVideo(user: UserEvent, file = videoFile()) {
  await user.upload(await addVideo(), file);
}

/** The one upload that has begun. */
async function begun(videos: ReturnType<typeof videosServer>, number = 1) {
  await waitFor(() => {
    expect(videos.uploads).toHaveLength(number);
  });
  const upload = videos.uploads[number - 1];
  if (upload === undefined) throw new Error('unreachable');
  return upload;
}

describe('A video put on a Link', () => {
  it('uploads as it is chosen, showing how far it is, and then plays there', async () => {
    const videos = videosServer();
    syncServer.seed('link', [film]);
    const user = userEvent.setup();
    renderApp(`/links/${film.id}`);

    await chooseVideo(user);
    const upload = await begun(videos);
    expect(upload.fields).toEqual({ linkId: film.id, file: 'IMG_0001.MOV' });
    upload.progress(0.42);
    const bar = await screen.findByRole('progressbar', { name: 'Загружаем видео' });
    await waitFor(() => {
      expect(bar).toHaveAttribute('aria-valuenow', '42');
    });
    upload.finish('v1');

    expect(await player()).toHaveAttribute('src', '/api/links/videos/v1');
    expect(screen.queryByRole('progressbar')).not.toBeInTheDocument();
    expect(screen.queryByLabelText('Добавить видео')).not.toBeInTheDocument();
    expect(screen.getByText('48 МБ')).toBeInTheDocument();
    // The rest of the Link is as it was.
    expect(screen.getByRole('link', { name: /^Открыть/ })).toHaveAttribute('href', film.address);
  });

  it('can be cancelled halfway, and stops when the screen is left', async () => {
    const videos = videosServer();
    syncServer.seed('link', [film]);
    const user = userEvent.setup();
    const app = renderApp(`/links/${film.id}`);
    await chooseVideo(user);
    const first = await begun(videos);

    await user.click(await screen.findByRole('button', { name: 'Отменить загрузку' }));

    await addVideo();
    expect(first.aborted).toBe(true);
    expect(screen.queryByRole('alert')).not.toBeInTheDocument();

    await chooseVideo(user);
    const second = await begun(videos, 2);
    await app.router.navigate('/links');
    await screen.findByRole('heading', { level: 1, name: 'Ссылки' });
    expect(second.aborted).toBe(true);
  });

  it('says why it was refused, by the app before sending or by the server', async () => {
    const videos = videosServer({ maxBytes: 20 });
    syncServer.seed('link', [film]);
    const user = userEvent.setup();
    renderApp(`/links/${film.id}`);

    await chooseVideo(user);
    const upload = await begun(videos);
    upload.refuse(415, 'link.video_unsupported');
    expect(await screen.findByRole('alert')).toHaveTextContent(
      'Подойдёт только видео MP4 или MOV, как снимает iPhone (H.264 или HEVC)',
    );

    await chooseVideo(user, new File(['x'.repeat(21)], 'a.mp4', { type: 'video/mp4' }));
    expect(await screen.findByText('Видео слишком большое: можно до 0,1 МБ')).toBeInTheDocument();
    await chooseVideo(user, new File(['RIFF1234AVI '], 'a.mp4', { type: 'video/mp4' }));
    expect(await screen.findByText(/Подойдёт только видео/)).toBeInTheDocument();
    expect(videos.uploads).toHaveLength(1);
  });

  it('needs a connection, also halfway', async () => {
    const videos = videosServer();
    syncServer.seed('link', [film]);
    const user = userEvent.setup();
    renderApp(`/links/${film.id}`);
    await chooseVideo(user);
    (await begun(videos)).lose();
    expect(await screen.findByRole('alert')).toHaveTextContent(
      'Чтобы загрузить видео, нужен интернет',
    );

    syncServer.goOffline();
    await chooseVideo(user);

    expect(await screen.findByRole('alert')).toHaveTextContent(
      'Чтобы загрузить видео, нужен интернет',
    );
    expect(videos.uploads).toHaveLength(1);
  });
});

describe('A video saved as a new Link', () => {
  /** «Новая ссылка» with a video chosen. */
  async function openWithVideo(user: UserEvent) {
    await screen.findByText('В этой папке пока нет ссылок');
    await user.click(navBarButton('Новая ссылка'));
    const sheet = await screen.findByRole('dialog', { name: 'Новая ссылка' });
    await user.upload(within(sheet).getByLabelText('Видео с телефона'), videoFile());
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
    expect(await within(sheet).findByRole('progressbar')).toBeInTheDocument();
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

describe('A Link with a video', () => {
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
    syncServer.seed('link', [kept]);
    renderApp(`/links/${film.id}`);
    const before = await player();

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

    expect(await addVideo()).toBeInTheDocument();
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
