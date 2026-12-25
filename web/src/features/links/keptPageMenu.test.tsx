import { screen, waitFor, within } from '@testing-library/react';
import userEvent, { type UserEvent } from '@testing-library/user-event';
import { http, HttpResponse } from 'msw';
import { beforeEach, describe, expect, it } from 'vitest';
import { anna, sessionHandler } from '@/test/fixtures';
import { asksForPages, folderRow, keptPage, linkRow, linkRows } from '@/test/links';
import { downloaderServer } from '@/test/linkVideos';
import { confirmDelete } from '@/test/listMenu';
import { openMoreMenu, pickFromMoreMenu } from '@/test/navBar';
import { renderApp } from '@/test/renderApp';
import { server } from '@/test/server';
import { announceChanges, reconnect, syncServer } from '@/test/syncServer';
import { layOutLines } from '@/test/textLines';

// «⋯» of a Link and its Kept page (spec #305, ticket #315): getting the post of a Link that has
// none, getting one again, and deleting it.

const cinema = folderRow(1, 'Полезное');
const post = linkRow(1, cinema.id, 'https://www.threads.com/@olga.hike/post/abc', {
  pageTitle: 'Аптечка в поход',
  pageDescription: 'Аптечка в поход с двумя детьми',
  pageReadable: true,
});
/** Of a source whose videos the Downloader gets; a Threads video comes with its post (#314). */
const instagramPost = { ...post, address: 'https://www.instagram.com/p/abc/' };
const FOLDER = `/links/folders/${cinema.id}`;
const LINK = `/links/${post.id}`;
const NEEDS_INTERNET = 'Чтобы скачать пост, нужен интернет';
const STAYED = 'Не получилось скачать. Осталась прежняя копия.';

beforeEach(() => {
  document.cookie = 'XSRF-TOKEN=token-from-server';
  server.use(sessionHandler({ bootstrapRequired: false, member: anna }).handler);
  syncServer.seed('folder', [cinema]);
  layOutLines(40);
});

/** The Link has a Kept page of these posts; `link`: more of its row. */
function seedKept(texts: string[], link: Record<string, unknown> = {}) {
  const { page, summary } = keptPage(post, 'olga.hike', texts);
  // The posts show no video, and the server says so (#314).
  syncServer.seed('link', [{ ...post, videoState: 'NOT_VIDEO', ...summary, ...link }]);
  syncServer.seed('kept_page', [page]);
  return page;
}

const opened = () => screen.findByRole('heading', { level: 1, name: 'Аптечка в поход' });
const more = () => screen.queryByRole('button', { name: 'Ещё' });

async function openMenu(user: UserEvent) {
  await openMoreMenu(user);
  return screen.findByRole('menu');
}
const entries = (menu: HTMLElement) =>
  within(menu)
    .getAllByRole('menuitem')
    .map((entry) => entry.textContent);

describe('«Скачать» in «⋯» of a Link without a Kept page', () => {
  it('gets the post that was never tried', async () => {
    const asked = asksForPages();
    syncServer.seed('link', [post]);
    const user = userEvent.setup();
    renderApp(LINK);

    await pickFromMoreMenu(user, 'Скачать');

    expect(await screen.findByText('Сохраняем пост…')).toBeInTheDocument();
    expect(asked).toEqual([post.id]);
    expect(more()).not.toBeInTheDocument();
  });

  it('gets the video and the post at once when neither was tried', async () => {
    const downloader = downloaderServer();
    const asked = asksForPages();
    syncServer.seed('link', [instagramPost]);
    const user = userEvent.setup();
    renderApp(LINK);
    const menu = await openMenu(user);
    expect(entries(menu)).toEqual(['Скачать']);

    await user.click(within(menu).getByRole('menuitem', { name: 'Скачать' }));

    expect(await screen.findByText('Сохраняем пост…')).toBeInTheDocument();
    expect(await screen.findByText('Ищем видео…')).toBeInTheDocument();
    expect(downloader.asked).toEqual([post.id]);
    expect(asked).toEqual([post.id]);
  });

  it('gets the post alone of a Threads Link, whose video comes with it', async () => {
    const downloader = downloaderServer();
    const asked = asksForPages();
    syncServer.seed('link', [post]);
    const user = userEvent.setup();
    renderApp(LINK);

    await pickFromMoreMenu(user, 'Скачать');

    expect(await screen.findByText('Сохраняем пост…')).toBeInTheDocument();
    expect(asked).toEqual([post.id]);
    expect(downloader.asked).toEqual([]);
  });

  it.each([
    { what: 'known to have no video', link: { videoState: 'NOT_VIDEO' } },
    { what: 'with a video', link: { videoId: 'v1', videoSize: 3e6 } },
  ])('gets only the post of a Link $what', async ({ link }) => {
    const downloader = downloaderServer();
    const asked = asksForPages();
    syncServer.seed('link', [{ ...instagramPost, ...link }]);
    const user = userEvent.setup();
    renderApp(LINK);

    await pickFromMoreMenu(user, 'Скачать');

    expect(await screen.findByText('Сохраняем пост…')).toBeInTheDocument();
    expect(asked).toEqual([post.id]);
    expect(downloader.asked).toEqual([]);
  });

  it('gets only the video of a Link whose page was tried', async () => {
    const downloader = downloaderServer();
    const asked = asksForPages();
    syncServer.seed('link', [{ ...instagramPost, pageState: 'NOTHING' }]);
    const user = userEvent.setup();
    renderApp(LINK);

    await pickFromMoreMenu(user, 'Скачать');

    expect(await screen.findByText('Ищем видео…')).toBeInTheDocument();
    expect(downloader.asked).toEqual([post.id]);
    expect(asked).toEqual([]);
  });

  it.each([
    { what: 'the app can’t read', link: { pageReadable: false } },
    { what: 'being kept', link: { pageState: 'SAVING' } },
    { what: 'that waits for the home downloader', link: { pageState: 'WAITING_FOR_HOME' } },
    { what: 'that failed', link: { pageState: 'FAILED' } },
    { what: 'with nothing to keep', link: { pageState: 'NOTHING' } },
  ])('is not there for a page $what', async ({ link }) => {
    syncServer.seed('link', [{ ...post, ...link }]);
    renderApp(LINK);
    await opened();

    expect(more()).not.toBeInTheDocument();
  });

  it('needs a connection, and says so once', async () => {
    const downloader = downloaderServer();
    const asked = asksForPages();
    syncServer.seed('link', [{ ...instagramPost, videoState: 'NOT_VIDEO' }]);
    const user = userEvent.setup();
    renderApp(LINK);
    const menu = await openMenu(user);
    syncServer.goOffline();

    await user.click(within(menu).getByRole('menuitem', { name: 'Скачать' }));

    expect(await screen.findByRole('alert')).toHaveTextContent(NEEDS_INTERNET);

    syncServer.goOnline();
    syncServer.change('link', post.id, { videoState: null });
    reconnect();
    await waitFor(async () => {
      expect(entries(await openMenu(user))).toEqual(['Скачать']);
    });
    syncServer.goOffline();
    await user.click(screen.getByRole('menuitem', { name: 'Скачать' }));

    await waitFor(() => {
      expect(screen.getByText('Чтобы скачать видео, нужен интернет')).toBeInTheDocument();
    });
    expect(screen.queryByText(NEEDS_INTERNET)).not.toBeInTheDocument();
    expect(downloader.asked).toEqual([]);
    expect(asked).toEqual([]);
  });
});

describe('«Скачать заново»', () => {
  it('gets the post again, the old one there until the new one is', async () => {
    const asked = asksForPages();
    const page = seedKept(['Пластыри']);
    const user = userEvent.setup();
    renderApp(LINK);
    await screen.findByText('Пластыри');
    const menu = await openMenu(user);
    expect(entries(menu)).toEqual(['Скачать заново', 'Удалить сохранённое']);

    await user.click(within(menu).getByRole('menuitem', { name: 'Скачать заново' }));

    expect(await screen.findByText('Сохраняем пост…')).toBeInTheDocument();
    expect(screen.getByText('Пластыри')).toBeInTheDocument();
    expect(asked).toEqual([post.id]);

    syncServer.change('kept_page', page.id, { parts: [{ kind: 'POST', text: 'Градусник' }] });
    syncServer.change('link', post.id, { pageState: null });
    await announceChanges();
    expect(await screen.findByText('Градусник')).toBeInTheDocument();
    expect(screen.queryByText('Сохраняем пост…')).not.toBeInTheDocument();
  });

  it('that waits for the home downloader says so under the old one', async () => {
    seedKept(['Пластыри'], { pageState: 'WAITING_FOR_HOME' });
    renderApp(LINK);

    expect(await screen.findByText('Пост сохранится позже')).toBeInTheDocument();
    expect(screen.getByText('Пластыри')).toBeInTheDocument();
  });

  it('that failed says that the old one stayed, and can be asked for again', async () => {
    const asked = asksForPages();
    seedKept(['Пластыри'], { pageState: 'FAILED' });
    const user = userEvent.setup();
    renderApp(LINK);

    expect(await screen.findByText(STAYED)).toBeInTheDocument();
    expect(screen.getByText('Пластыри')).toBeInTheDocument();
    await pickFromMoreMenu(user, 'Скачать заново');

    expect(await screen.findByText('Сохраняем пост…')).toBeInTheDocument();
    expect(screen.queryByText(STAYED)).not.toBeInTheDocument();
    expect(asked).toEqual([post.id]);
  });

  it('needs a connection, and says so', async () => {
    const asked = asksForPages();
    seedKept(['Пластыри']);
    const user = userEvent.setup();
    renderApp(LINK);
    const menu = await openMenu(user);
    syncServer.goOffline();

    await user.click(within(menu).getByRole('menuitem', { name: 'Скачать заново' }));

    expect(await screen.findByRole('alert')).toHaveTextContent(NEEDS_INTERNET);
    expect(screen.getByText('Пластыри')).toBeInTheDocument();
    expect(asked).toEqual([]);
  });

  it('leaves the row as it is', async () => {
    seedKept(['1/ Раз', '2/ Два'], { pageState: 'FAILED' });
    renderApp(FOLDER);

    await waitFor(() => {
      expect(linkRows('Ссылки')[0]).toMatch(/Threads · 2 поста$/);
    });
  });
});

describe('«Удалить сохранённое»', () => {
  it('asks first, and «Отменить» leaves it', async () => {
    const page = seedKept(['Пластыри']);
    const user = userEvent.setup();
    renderApp(LINK);
    await pickFromMoreMenu(user, 'Удалить сохранённое');

    const asking = await screen.findByRole('dialog', { name: 'Удалить сохранённое?' });
    expect(asking).toHaveTextContent('Текст и фото удалятся у всех, ссылка останется.');
    await user.click(within(asking).getByRole('button', { name: 'Отменить' }));

    await waitFor(() => {
      expect(screen.queryByRole('dialog')).not.toBeInTheDocument();
    });
    expect(screen.getByText('Пластыри')).toBeInTheDocument();
    expect(syncServer.row('kept_page', page.id)).toBeDefined();
  });

  it('deletes the post alone: the Link and its video stay, «Описание» is back', async () => {
    seedKept(['Пластыри'], { videoId: 'v1', videoSize: 3e6, videoState: null });
    const user = userEvent.setup();
    renderApp(LINK);
    await screen.findByText('Пластыри');
    await pickFromMoreMenu(user, 'Удалить сохранённое');

    await confirmDelete(user);

    expect(await screen.findByRole('textbox', { name: 'Описание' })).toHaveValue(
      'Аптечка в поход с двумя детьми',
    );
    expect(screen.queryByText('Пластыри')).not.toBeInTheDocument();
    await waitFor(() => {
      expect(syncServer.rows('kept_page')).toEqual([]);
    });
    expect(syncServer.row('link', post.id)).toMatchObject({ videoId: 'v1', keptPosts: null });
    expect(screen.getByLabelText('Аптечка в поход', { selector: 'video' })).toBeInTheDocument();
    expect(entries(await openMenu(user))).toEqual(['Скачать']);
  });

  it('works without a connection, and is sent later', async () => {
    seedKept(['1/ Раз', '2/ Два']);
    const user = userEvent.setup();
    const app = renderApp(LINK);
    await screen.findByText('1/ Раз');
    syncServer.goOffline();
    await pickFromMoreMenu(user, 'Удалить сохранённое');

    await confirmDelete(user);

    expect(await screen.findByRole('textbox', { name: 'Описание' })).toBeInTheDocument();
    expect(screen.queryByText('1/ Раз')).not.toBeInTheDocument();
    await app.router.navigate(FOLDER);
    await waitFor(() => {
      expect(linkRows('Ссылки')[0]).toMatch(/Threads$/);
    });
    expect(syncServer.rows('kept_page')).toHaveLength(1);

    syncServer.goOnline();
    reconnect();
    await waitFor(() => {
      expect(syncServer.rows('kept_page')).toEqual([]);
    });
  });

  it('stays done when the Link comes as it was before that was sent', async () => {
    seedKept(['1/ Раз', '2/ Два']);
    const user = userEvent.setup();
    const app = renderApp(LINK);
    await screen.findByText('1/ Раз');
    const release = syncServer.holdPulls();
    const pulls = syncServer.pulls.length;
    syncServer.change('link', post.id, { note: 'Для похода' });
    await announceChanges();
    await waitFor(() => {
      expect(syncServer.pulls.length).toBeGreaterThan(pulls);
    });
    server.use(http.post('/api/sync/push', () => HttpResponse.error()));
    await pickFromMoreMenu(user, 'Удалить сохранённое');
    await confirmDelete(user);
    await screen.findByRole('textbox', { name: 'Описание' });

    release();

    expect(await screen.findByDisplayValue('Для похода')).toBeInTheDocument();
    expect(screen.getByRole('textbox', { name: 'Описание' })).toBeInTheDocument();
    expect(syncServer.rows('kept_page')).toHaveLength(1);
    await app.router.navigate(FOLDER);
    await waitFor(() => {
      expect(linkRows('Ссылки')[0]).toMatch(/Threads$/);
    });
  });
});

describe('The server that refuses to read the page', () => {
  it('has its reason told on the Link’s screen', async () => {
    server.use(
      http.post('/api/links/kept-pages', () =>
        HttpResponse.json({ code: 'link.source_unknown', params: {} }, { status: 409 }),
      ),
    );
    syncServer.seed('link', [post]);
    const user = userEvent.setup();
    renderApp(LINK);

    await pickFromMoreMenu(user, 'Скачать');

    expect(await screen.findByRole('alert')).not.toBeEmptyDOMElement();
  });
});
