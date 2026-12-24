import { screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { http, HttpResponse } from 'msw';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { localStore } from '@/shared/sync/localStore';
import { anna, sessionHandler } from '@/test/fixtures';
import { folderRow, keptPage, linkRow, linkRows } from '@/test/links';
import { downloaderServer } from '@/test/linkVideos';
import { backLink } from '@/test/navBar';
import { upgradeStoreFrom } from '@/test/olderStore';
import { renderApp } from '@/test/renderApp';
import { server } from '@/test/server';
import { announceChanges, syncServer } from '@/test/syncServer';
import { layOutLines } from '@/test/textLines';

// A Link's Kept page (spec #305, ticket #308): what the Link's screen, its reading screen and its
// row show of the post or thread the server keeps, and of how that goes.

const cinema = folderRow(1, 'Полезное');
const post = linkRow(1, cinema.id, 'https://www.threads.com/@olga.hike/post/abc', {
  pageTitle: 'Аптечка в поход',
  pageDescription: 'Аптечка в поход с двумя детьми',
});
const FOLDER = `/links/folders/${cinema.id}`;
const LINK = `/links/${post.id}`;
const READING = `${LINK}/read`;
const LONG = Array.from({ length: 9 }, (_, i) => `Строка ${String(i + 1)}`).join('\n');

beforeEach(() => {
  document.cookie = 'XSRF-TOKEN=token-from-server';
  server.use(sessionHandler({ bootstrapRequired: false, member: anna }).handler);
  syncServer.seed('folder', [cinema]);
  layOutLines(40);
});
afterEach(() => {
  vi.restoreAllMocks();
  vi.unstubAllGlobals();
});

/** The Link has this Kept page: its first post, then its continuations. */
function seedKept(texts: string[], { incomplete = false, link = {} } = {}) {
  const { page, summary } = keptPage(post, 'olga.hike', texts, incomplete);
  syncServer.seed('link', [{ ...post, ...summary, ...link }]);
  syncServer.seed('kept_page', [page]);
  return page;
}

const thread = (posts: number) =>
  Array.from({ length: posts }, (_, i) => `${String(i + 1)}/ Совет`);
const opened = () => screen.findByRole('heading', { level: 1, name: 'Аптечка в поход' });
const readAll = () => screen.queryByRole('link', { name: 'Читать полностью' });
/** `a` stands before `b` on the screen. */
function expectBefore(a: Element, b: Element) {
  expect(a.compareDocumentPosition(b) & Node.DOCUMENT_POSITION_FOLLOWING).toBeTruthy();
}

describe('The screen of a Link with a Kept page', () => {
  it('shows a short post whole, above «Открыть», without the page’s description', async () => {
    seedKept(['Пластыри берите\nтрёх размеров']);
    renderApp(LINK);

    const section = await screen.findByRole('region', { name: 'olga.hike' });
    const text = within(section).getByText(/Пластыри берите\s+трёх размеров/);
    expectBefore(text, screen.getByRole('link', { name: /^Открыть/ }));
    expect(readAll()).not.toBeInTheDocument();
    expect(screen.queryByRole('textbox', { name: 'Описание' })).not.toBeInTheDocument();
    expect(screen.getByRole('textbox', { name: 'Заметка' })).toBeInTheDocument();
  });

  it('stands below the video', async () => {
    seedKept(['Пластыри'], { link: { videoId: 'v1', videoSize: 3e6 } });
    renderApp(LINK);

    expectBefore(
      await screen.findByLabelText('Аптечка в поход', { selector: 'video' }),
      await screen.findByText('Пластыри'),
    );
  });

  it('shows the start of a long post, and leads to the whole', async () => {
    seedKept([LONG]);
    const user = userEvent.setup();
    renderApp(LINK);
    await screen.findByRole('region', { name: 'olga.hike' });

    await user.click(await screen.findByRole('link', { name: 'Читать полностью' }));

    expect(await screen.findByRole('heading', { level: 1, name: 'olga.hike' })).toBeInTheDocument();
    expect(screen.getByText(/Строка 9/)).toBeInTheDocument();
  });

  it('shows the start of any thread, how short it may be, and how many posts it has', async () => {
    seedKept(thread(25));
    renderApp(LINK);

    const section = await screen.findByRole('region', { name: 'olga.hike · 25 постов' });
    expect(within(section).getByText('1/ Совет')).toBeInTheDocument();
    expect(within(section).queryByText('2/ Совет')).not.toBeInTheDocument();
    expect(readAll()).toBeInTheDocument();
  });

  it('keeps «Описание» with the Member’s own, until it is cleared', async () => {
    seedKept(['Пластыри'], { link: { description: 'Взять летом' } });
    const user = userEvent.setup();
    renderApp(LINK);
    const description = await screen.findByRole('textbox', { name: 'Описание' });
    expect(description).toHaveValue('Взять летом');

    await user.clear(description);
    await user.tab();

    await waitFor(() => {
      expect(screen.queryByRole('textbox', { name: 'Описание' })).not.toBeInTheDocument();
    });
    await waitFor(() => {
      expect(syncServer.row('link', post.id)).toMatchObject({ description: null });
    });
  });

  it('says when it was kept only in part', async () => {
    seedKept(['Пластыри'], { incomplete: true });
    renderApp(LINK);

    expect(await screen.findByText('Сохранено не полностью')).toBeInTheDocument();
  });

  it('shows markup in a post as its text', async () => {
    seedKept(['<img src=x onerror=alert(1)><b>Раз</b>']);
    renderApp(LINK);

    const text = await screen.findByText('<img src=x onerror=alert(1)><b>Раз</b>');
    expect(text.querySelector('b, img')).toBeNull();
  });
});

describe('A Link whose page is being kept', () => {
  it('says so, and shows the post by itself once it is there', async () => {
    syncServer.seed('link', [{ ...post, pageState: 'SAVING' }]);
    renderApp(LINK);
    expect(await screen.findByText('Сохраняем пост…')).toBeInTheDocument();
    expect(screen.getByRole('textbox', { name: 'Описание' })).toBeInTheDocument();

    const { page, summary } = keptPage(post, 'olga.hike', ['Пластыри']);
    syncServer.seed('kept_page', [page]);
    syncServer.change('link', post.id, summary);
    await announceChanges();

    expect(await screen.findByText('Пластыри')).toBeInTheDocument();
    expect(screen.queryByText('Сохраняем пост…')).not.toBeInTheDocument();
  });

  it('that comes while a Member writes their own «Описание» leaves it to them', async () => {
    syncServer.seed('link', [{ ...post, pageState: 'SAVING' }]);
    const user = userEvent.setup();
    renderApp(LINK);
    const description = await screen.findByRole('textbox', { name: 'Описание' });
    await user.clear(description);
    await user.type(description, 'Взять летом');

    const { page, summary } = keptPage(post, 'olga.hike', ['Пластыри']);
    syncServer.seed('kept_page', [page]);
    syncServer.change('link', post.id, summary);
    await announceChanges();
    await screen.findByText('Пластыри');

    expect(screen.getByRole('textbox', { name: 'Описание' })).toHaveValue('Взять летом');
    await user.tab();
    await waitFor(() => {
      expect(syncServer.row('link', post.id)).toMatchObject({ description: 'Взять летом' });
    });
  });

  it('that failed can be tried again', async () => {
    const asked = asksServer();
    syncServer.seed('link', [{ ...post, pageState: 'FAILED' }]);
    const user = userEvent.setup();
    renderApp(LINK);
    expect(await screen.findByText('Не получилось скачать')).toBeInTheDocument();

    await user.click(screen.getByRole('button', { name: 'Попробовать ещё раз' }));

    expect(await screen.findByText('Сохраняем пост…')).toBeInTheDocument();
    expect(screen.queryByText('Не получилось скачать')).not.toBeInTheDocument();
    expect(asked).toEqual([post.id]);
  });

  it('can be tried again only with a connection, and says so', async () => {
    const asked = asksServer();
    syncServer.seed('link', [{ ...post, pageState: 'FAILED' }]);
    const user = userEvent.setup();
    renderApp(LINK);
    const retry = await screen.findByRole('button', { name: 'Попробовать ещё раз' });
    syncServer.goOffline();

    await user.click(retry);

    expect(await screen.findByRole('alert')).toHaveTextContent(
      'Чтобы скачать пост, нужен интернет',
    );
    expect(asked).toEqual([]);
  });

  it('says nothing of a page with nothing to keep, or of a state it doesn’t know', async () => {
    syncServer.seed('link', [{ ...post, pageState: 'NOTHING' }]);
    renderApp(LINK);
    await opened();
    expect(screen.queryByText(/пост|скачать/i)).not.toBeInTheDocument();

    syncServer.change('link', post.id, { pageState: 'LATER', title: 'Аптечка' });
    await announceChanges();
    await screen.findByRole('heading', { level: 1, name: 'Аптечка' });
    expect(screen.queryByText(/пост|скачать/i)).not.toBeInTheDocument();
  });
});

/** The server takes the asking: the Links asked for, each being kept since. */
function asksServer(): string[] {
  const asked: string[] = [];
  server.use(
    http.post<never, { linkId: string }>('/api/links/kept-pages', async ({ request }) => {
      const { linkId } = await request.json();
      asked.push(linkId);
      syncServer.change('link', linkId, { pageState: 'SAVING' });
      return new HttpResponse(null, { status: 204 });
    }),
  );
  return asked;
}

describe('The reading screen', () => {
  it('shows the author, how many posts, and every one in order', async () => {
    seedKept(['Аптечка\nв поход', '1/ Пластыри', '2/ <i>Градусник</i>']);
    renderApp(READING);

    await screen.findByRole('heading', { level: 1, name: 'olga.hike · 3 поста' });
    const texts = [...screen.getByRole('main').querySelectorAll('p')].map((p) => p.textContent);
    expect(texts).toEqual(['Аптечка\nв поход', '1/ Пластыри', '2/ <i>Градусник</i>']);
  });

  it('goes back to the Link, which still goes back to where it was opened from', async () => {
    seedKept(thread(2));
    const user = userEvent.setup();
    renderApp('/links?q=аптечка');
    await user.click(await screen.findByRole('link', { name: /Аптечка в поход/ }));
    await opened();
    const before = backLink().textContent;
    await user.click(await screen.findByRole('link', { name: 'Читать полностью' }));
    await screen.findByRole('heading', { level: 1, name: 'olga.hike · 2 поста' });
    expect(backLink()).toHaveTextContent('Ссылка');

    await user.click(backLink());

    await opened();
    expect(before).not.toBe(cinema.name);
    expect(backLink()).toHaveTextContent(before);
  });

  it('opens on a cold start without a connection', async () => {
    seedKept(thread(3));
    const { unmount } = renderApp(LINK);
    await screen.findByText('1/ Совет');
    unmount();

    renderApp(READING, { offline: true });

    expect(await screen.findByText('3/ Совет')).toBeInTheDocument();
  });

  it('says when it was kept only in part', async () => {
    seedKept(thread(3), { incomplete: true });
    renderApp(READING);

    expect(await screen.findByText('Сохранено не полностью')).toBeInTheDocument();
  });

  it('says that the Kept page is gone, also while it is open', async () => {
    const page = seedKept(thread(3));
    renderApp(READING);
    await screen.findByText('3/ Совет');

    syncServer.change('kept_page', page.id, 'deleted');
    await announceChanges();

    expect(await screen.findByRole('alert')).toHaveTextContent('Сохранённого поста нет');
    expect(screen.queryByText('3/ Совет')).not.toBeInTheDocument();
    expect(backLink()).toHaveAttribute('href', LINK);
  });

  it('says that the Link is gone, with its Folder made Private too', async () => {
    seedKept(thread(3));
    renderApp(READING);
    await screen.findByText('3/ Совет');

    syncServer.change('folder', cinema.id, 'deleted');
    await announceChanges();

    expect(await screen.findByRole('alert')).toHaveTextContent('Такой ссылки нет');
    expect(screen.queryByText('3/ Совет')).not.toBeInTheDocument();
  });
});

describe('A Link’s row', () => {
  it('says how many posts a thread has, with its video, or how far keeping it is', async () => {
    downloaderServer();
    const states: Record<string, unknown>[] = [
      { keptPosts: 25 },
      { keptPosts: 21, videoId: 'v1', videoSize: 3e6 },
      { keptPosts: 2, videoState: 'DOWNLOADING' },
      { keptPosts: 1 },
      { keptPosts: 1, videoId: 'v2', videoSize: 3e6 },
      { keptPosts: 4, keptIncomplete: true },
      { pageState: 'SAVING' },
      { pageState: 'FAILED' },
      { pageState: 'NOTHING' },
      {},
    ];
    syncServer.seed(
      'link',
      states.map((state, i) =>
        linkRow(20 - i, cinema.id, post.address, { title: `№${String(i)}`, ...state }),
      ),
    );
    renderApp(FOLDER);

    await waitFor(() => {
      expect(linkRows('Ссылки').map((row) => row.replace(/^.*№\d \| /, ''))).toEqual([
        'threads.com · 25 постов',
        'threads.com · 21 пост, видео',
        'threads.com · 2 поста, скачиваем видео',
        'threads.com',
        'threads.com · видео',
        'threads.com · 4 поста',
        'threads.com · сохраняем пост',
        'threads.com · пост не скачался',
        'threads.com',
        'threads.com',
      ]);
    });
  });

  it('says it in the search too', async () => {
    seedKept(thread(5));
    renderApp('/links?q=аптечка');

    await waitFor(() => {
      expect(linkRows('Найдено')[0]).toMatch(/Полезное · threads\.com · 5 постов$/);
    });
  });
});

describe('The local store', () => {
  it('of an older app gets the Kept pages it skipped', async () => {
    seedKept(thread(3));
    await upgradeStoreFrom(25, async (older) => {
      await older.table('meta').bulkPut([
        { key: 'version', value: 1000 },
        { key: 'tables', value: ['folder', 'link', 'folder_mute'] },
      ]);
      await older.table('folder').put(cinema);
      await older.table('link').put(post);
    });

    renderApp(READING);

    expect(await screen.findByText('3/ Совет')).toBeInTheDocument();
  });

  it('drops a Kept page with its Link', async () => {
    seedKept(thread(3));
    const user = userEvent.setup();
    const { unmount } = renderApp(LINK);
    await screen.findByText('1/ Совет');
    await user.click(screen.getByRole('button', { name: 'Удалить ссылку' }));
    const question = await screen.findByRole('dialog');
    await user.click(within(question).getByRole('button', { name: 'Удалить' }));
    await waitFor(() => {
      expect(syncServer.rows('kept_page')).toEqual([]);
    });
    await waitFor(async () => {
      expect(await localStore.rows('kept_page').count()).toBe(0);
    });
    unmount();

    renderApp(READING, { offline: true });

    expect(await screen.findByRole('alert')).toHaveTextContent('Такой ссылки нет');
  });
});
