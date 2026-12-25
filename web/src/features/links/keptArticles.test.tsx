import { screen, waitFor, within } from '@testing-library/react';
import userEvent, { type UserEvent } from '@testing-library/user-event';
import { http, HttpResponse } from 'msw';
import { beforeEach, describe, expect, it } from 'vitest';
import { isAfter } from '@/test/dom';
import { anna, sessionHandler } from '@/test/fixtures';
import {
  asksForPages,
  folderRow,
  keepsArticles,
  keptArticle,
  keptPicture,
  linkRow,
  linkRows,
  type ArticlePartSeed,
} from '@/test/links';
import { downloaderServer } from '@/test/linkVideos';
import { confirmDelete, menuEntries } from '@/test/listMenu';
import { backLink, openMoreMenu, pickFromMoreMenu } from '@/test/navBar';
import { renderApp } from '@/test/renderApp';
import { server } from '@/test/server';
import { announceChanges, reconnect, syncServer } from '@/test/syncServer';
import { layOutLines } from '@/test/textLines';
import { searchPath } from './linksPaths';

// The trial of keeping articles (spec #305, ticket #319): «Сохранить текст» of a Link whose site is
// no known source nor YouTube, how that goes, and the article on the Link's screen, to read, and in a row.

const cinema = folderRow(1, 'Полезное');
const article = linkRow(1, cinema.id, 'https://velo.example/kak-vybrat', {
  pageTitle: 'Как выбрать велосипед',
  pageDescription: 'Рост важнее возраста',
});
const FOLDER = `/links/folders/${cinema.id}`;
const LINK = `/links/${article.id}`;
/** Of another Link, on no known source. */
const OTHER = `/links/${linkRow(2, cinema.id, '').id}`;
const READING = `${LINK}/read`;
const SAVE = 'Сохранить текст';
const NOTHING = 'Не нашли здесь статью';

const PARTS: ArticlePartSeed[] = [
  { kind: 'HEADING', text: 'Как выбрать велосипед' },
  { kind: 'PARAGRAPH', text: 'Рост важнее возраста.' },
  { kind: 'PICTURE', text: 'Рама', media: [keptPicture('p1')] },
  { kind: 'HEADING', text: 'Колёса' },
  { kind: 'PARAGRAPH', text: '• 12 дюймов\n• 14 дюймов' },
];

beforeEach(() => {
  document.cookie = 'XSRF-TOKEN=token-from-server';
  server.use(sessionHandler({ bootstrapRequired: false, member: anna }).handler);
  syncServer.seed('folder', [cinema]);
  layOutLines(40);
});

function seedArticle(link: Record<string, unknown> = {}, parts = PARTS) {
  const { page, summary } = keptArticle(article, 'Вера Колесова', parts);
  syncServer.seed('link', [{ ...article, ...summary, ...link }]);
  syncServer.seed('kept_page', [page]);
  return page;
}

const opened = () => screen.findByRole('heading', { level: 1, name: 'Как выбрать велосипед' });
const more = () => screen.queryByRole('button', { name: 'Ещё' });

async function entries(user: UserEvent) {
  await openMoreMenu(user);
  await screen.findByRole('menu');
  return menuEntries();
}

/** The server's answer to `asksForPages`, with the next pull. */
async function comes(fields: Record<string, unknown>) {
  syncServer.change('link', article.id, fields);
  await announceChanges();
}

describe('«Сохранить текст» in «⋯»', () => {
  it('has the article kept, and shows it once it is there', async () => {
    keepsArticles();
    const asked = asksForPages();
    syncServer.seed('link', [article]);
    const user = userEvent.setup();
    renderApp(LINK);

    await pickFromMoreMenu(user, SAVE);

    expect(await screen.findByText('Сохраняем текст…')).toBeInTheDocument();
    expect(asked).toEqual([article.id]);
    expect(more()).not.toBeInTheDocument();

    const { page, summary } = keptArticle(article, 'Вера Колесова', PARTS);
    syncServer.seed('kept_page', [page]);
    await comes(summary);
    expect(await screen.findByRole('region', { name: 'Вера Колесова' })).toHaveTextContent(
      'Рост важнее возраста.',
    );
  });

  it('is beside «Скачать» of the video', async () => {
    keepsArticles();
    downloaderServer();
    syncServer.seed('link', [article]);
    const user = userEvent.setup();
    renderApp(LINK);

    await openMoreMenu(user);

    await waitFor(() => {
      expect(menuEntries()).toEqual(['Скачать', SAVE]);
    });
  });

  it('is there for Telegram’s own site, which has no posts', async () => {
    keepsArticles();
    syncServer.seed('link', [{ ...article, address: 'https://telegram.org/blog/a' }]);
    const user = userEvent.setup();
    renderApp(LINK);
    await opened();

    expect(await entries(user)).toEqual([SAVE]);
  });

  it('is not there without the trial', async () => {
    syncServer.seed('link', [article]);
    renderApp(LINK);
    await opened();

    expect(more()).not.toBeInTheDocument();
  });

  it.each([
    'https://www.instagram.com/olga.hike/',
    'https://www.threads.com/@olga.hike',
    'https://t.me/marina_pechet',
  ])('is not there for a known source: %s', async (address) => {
    keepsArticles();
    syncServer.seed('link', [{ ...article, address }, linkRow(2, cinema.id, 'https://a.example/')]);
    const user = userEvent.setup();
    const app = renderApp(OTHER);
    expect(await entries(user)).toEqual([SAVE]); // The trial is known to be on by now.

    await app.router.navigate(LINK);
    await opened();

    expect(more()).not.toBeInTheDocument();
  });

  it.each([
    'https://youtu.be/dune',
    'https://www.youtube.com/watch?v=dune',
    'https://m.youtube.com/watch?v=dune',
  ])('is not there for YouTube, only «Скачать» of the video: %s', async (address) => {
    keepsArticles();
    downloaderServer();
    syncServer.seed('link', [{ ...article, address }, linkRow(2, cinema.id, 'https://a.example/')]);
    const user = userEvent.setup();
    const app = renderApp(OTHER);
    await openMoreMenu(user);
    await waitFor(() => {
      expect(menuEntries()).toEqual(['Скачать', SAVE]); // The trial is known to be on by now.
    });
    await user.keyboard('{Escape}');

    await app.router.navigate(LINK);
    await opened();

    expect(await entries(user)).toEqual(['Скачать']);
  });

  it('leaves no «⋯» for YouTube when there is nothing else in it', async () => {
    keepsArticles();
    syncServer.seed('link', [
      { ...article, address: 'https://youtu.be/dune' },
      linkRow(2, cinema.id, 'https://a.example/'),
    ]);
    const user = userEvent.setup();
    const app = renderApp(OTHER);
    expect(await entries(user)).toEqual([SAVE]); // The trial is known to be on by now.

    await app.router.navigate(LINK);
    await opened();

    expect(more()).not.toBeInTheDocument();
  });

  it('is not there for a video from the phone', async () => {
    keepsArticles();
    syncServer.seed('link', [
      { ...article, address: null, videoId: 'v1', videoSize: 3e6 },
      linkRow(2, cinema.id, 'https://a.example/'),
    ]);
    const user = userEvent.setup();
    const app = renderApp(OTHER);
    expect(await entries(user)).toEqual([SAVE]); // The trial is known to be on by now.

    await app.router.navigate(LINK);
    await opened();

    expect(more()).not.toBeInTheDocument();
  });

  it('is there offline once the server said so, and says that it needs a connection', async () => {
    keepsArticles();
    const asked = asksForPages();
    syncServer.seed('link', [article]);
    const user = userEvent.setup();
    renderApp(LINK);
    expect(await entries(user)).toEqual([SAVE]);
    syncServer.goOffline();

    await user.click(screen.getByRole('menuitem', { name: SAVE }));

    expect(await screen.findByRole('alert')).toHaveTextContent(
      'Чтобы сохранить текст, нужен интернет',
    );
    expect(asked).toEqual([]);
    syncServer.goOnline();
    reconnect();
  });
});

describe('Keeping an article that didn’t work', () => {
  it('says that there is none, until the next visit', async () => {
    keepsArticles();
    asksForPages();
    syncServer.seed('link', [article]);
    const user = userEvent.setup();
    const app = renderApp(LINK);
    await pickFromMoreMenu(user, SAVE);
    await screen.findByText('Сохраняем текст…');

    await comes({ pageState: 'NOTHING' });

    expect(await screen.findByText(NOTHING)).toBeInTheDocument();
    expect(screen.queryByText('Сохраняем текст…')).not.toBeInTheDocument();
    expect(await entries(user)).toEqual([SAVE]);
    await user.keyboard('{Escape}');
    await app.router.navigate(FOLDER);
    await waitFor(() => {
      expect(linkRows('Ссылки')[0]).toMatch(/velo\.example$/);
    });
    await app.router.navigate(LINK);
    await opened();
    expect(screen.queryByText(NOTHING)).not.toBeInTheDocument();
  });

  it('says that there is none also when the answer came with the asking', async () => {
    keepsArticles();
    server.use(
      http.post('/api/links/kept-pages', () => {
        syncServer.change('link', article.id, { pageState: 'NOTHING' });
        return new HttpResponse(null, { status: 204 });
      }),
    );
    syncServer.seed('link', [article]);
    const user = userEvent.setup();
    renderApp(LINK);

    await pickFromMoreMenu(user, SAVE);

    expect(await screen.findByText(NOTHING)).toBeInTheDocument();
  });

  it('says nothing of a known source’s page with nothing to keep', async () => {
    asksForPages();
    syncServer.seed('link', [
      {
        ...article,
        address: 'https://t.me/marina_pechet/7',
        pageReadable: true,
        pageState: 'SAVING',
      },
    ]);
    renderApp(LINK);
    await screen.findByText('Сохраняем пост…');

    await comes({ pageState: 'NOTHING' });

    await waitFor(() => {
      expect(screen.queryByText('Сохраняем пост…')).not.toBeInTheDocument();
    });
    expect(screen.queryByText(NOTHING)).not.toBeInTheDocument();
  });

  it('can be tried again while the trial is on', async () => {
    keepsArticles();
    const asked = asksForPages();
    syncServer.seed('link', [{ ...article, pageState: 'FAILED' }]);
    const user = userEvent.setup();
    renderApp(LINK);
    expect(await screen.findByText('Не получилось скачать')).toBeInTheDocument();

    await user.click(await screen.findByRole('button', { name: 'Попробовать ещё раз' }));

    expect(await screen.findByText('Сохраняем текст…')).toBeInTheDocument();
    expect(asked).toEqual([article.id]);
  });

  it('is only said without the trial', async () => {
    syncServer.seed('link', [{ ...article, pageState: 'FAILED' }]);
    renderApp(LINK);

    expect(await screen.findByText('Не получилось скачать')).toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Попробовать ещё раз' })).not.toBeInTheDocument();
  });

  it('says that the text comes later from the home downloader', async () => {
    syncServer.seed('link', [{ ...article, pageState: 'WAITING_FOR_HOME' }]);
    renderApp(LINK);

    expect(await screen.findByText('Текст сохранится позже')).toBeInTheDocument();
  });
});

describe('A kept article', () => {
  it('shows its start without its title, and leads to the whole', async () => {
    seedArticle();
    const user = userEvent.setup();
    renderApp(LINK);

    const start = await screen.findByRole('region', { name: 'Вера Колесова' });
    expect(start).toHaveTextContent('Рост важнее возраста.');
    expect(start).not.toHaveTextContent('Как выбрать велосипед');
    expect(screen.queryByRole('textbox', { name: 'Описание' })).not.toBeInTheDocument();
    expect(isAfter(screen.getByRole('link', { name: /^Открыть/ }), start)).toBe(true);
    await user.click(within(start).getByRole('link', { name: 'Читать полностью' }));

    expect(
      await screen.findByRole('heading', { level: 1, name: 'Вера Колесова' }),
    ).toBeInTheDocument();
    expect(backLink()).toHaveAttribute('href', LINK);
  });

  it('is read in order, with its headings, pictures and their captions, as one text', async () => {
    seedArticle();
    renderApp(READING);

    const title = await screen.findByRole('heading', { level: 2, name: 'Как выбрать велосипед' });
    const order = [
      title,
      screen.getByText('Рост важнее возраста.'),
      screen.getByRole('group', { name: 'Фотографии' }),
      screen.getByText('Рама'),
      screen.getByRole('heading', { level: 2, name: 'Колёса' }),
      screen.getByText(/• 12 дюймов\s+• 14 дюймов/),
    ];
    order.slice(1).forEach((part, i) => {
      expect(isAfter(part, order[i] as HTMLElement)).toBe(true);
    });
  });

  it('says when it is not whole, on both screens', async () => {
    seedArticle({ keptIncomplete: true });
    const app = renderApp(LINK);
    expect(await screen.findByText('Сохранено не полностью')).toBeInTheDocument();

    await app.router.navigate(READING);

    await screen.findByRole('heading', { level: 1, name: 'Вера Колесова' });
    expect(screen.getByText('Сохранено не полностью')).toBeInTheDocument();
  });

  it('shows markup in it as its text', async () => {
    seedArticle({}, [{ kind: 'PARAGRAPH', text: '<img src=x onerror=alert(1)><b>Раз</b>' }]);
    renderApp(READING);

    const text = await screen.findByText('<img src=x onerror=alert(1)><b>Раз</b>');
    expect(text.querySelector('b, img')).toBeNull();
  });

  it('is an article in a row, whatever pictures it has', async () => {
    seedArticle();
    renderApp(FOLDER);

    await waitFor(() => {
      expect(linkRows('Ссылки')[0]).toMatch(/velo\.example · статья$/);
    });
  });

  it.each([
    ['SAVING', 'сохраняем текст'],
    ['WAITING_FOR_HOME', 'текст позже'],
    ['FAILED', 'текст не скачался'],
  ])('that isn’t there yet says so in a row: %s', async (pageState, mark) => {
    syncServer.seed('link', [{ ...article, pageState }]);
    renderApp(FOLDER);

    await waitFor(() => {
      expect(linkRows('Ссылки')[0]).toMatch(new RegExp(`velo\\.example · ${mark}$`));
    });
  });

  it('is got again, or deleted, while the trial is on', async () => {
    keepsArticles();
    const asked = asksForPages();
    seedArticle();
    const user = userEvent.setup();
    renderApp(LINK);
    await openMoreMenu(user);
    await waitFor(() => {
      expect(menuEntries()).toEqual(['Скачать заново', 'Удалить сохранённое']);
    });

    await user.click(screen.getByRole('menuitem', { name: 'Скачать заново' }));

    expect(await screen.findByText('Сохраняем текст…')).toBeInTheDocument();
    expect(screen.getByText(/Рост важнее возраста\./)).toBeInTheDocument();
    expect(asked).toEqual([article.id]);
  });

  it('is still found, and can only be deleted, after the trial', async () => {
    seedArticle();
    const user = userEvent.setup();
    renderApp(searchPath('важнее ВОЗРАСТА.'));
    await user.click(await screen.findByRole('link', { name: /velo\.example · статья/ }));
    await screen.findByText(/Рост важнее возраста\./);
    expect(await entries(user)).toEqual(['Удалить сохранённое']);
    await user.click(screen.getByRole('menuitem', { name: 'Удалить сохранённое' }));

    await confirmDelete(user);

    await waitFor(() => {
      expect(syncServer.rows('kept_page')).toEqual([]);
    });
    expect(screen.queryByText(/Рост важнее возраста\./)).not.toBeInTheDocument();
    expect(more()).not.toBeInTheDocument();
  });
});
