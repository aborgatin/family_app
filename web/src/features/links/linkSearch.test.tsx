import { screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import cases from '@/shared/cases/linkSearch.json';
import { anna, sessionHandler } from '@/test/fixtures';
import { watchPage } from '@/test/dom';
import { folderRow, keptPage, linkRow, linkRows } from '@/test/links';
import { backLink } from '@/test/navBar';
import { renderApp } from '@/test/renderApp';
import { server } from '@/test/server';
import { announceChanges, syncServer } from '@/test/syncServer';
import { makeUnreadable } from '@/test/unreadableTable';
import { searchPath } from './linksPaths';

// Finding a Link by what its Kept page says (spec #305, ticket #316): its author and any post.

const cinema = folderRow(1, 'Кино');
const saved = cases.links.map(({ kept, address, ...fields }, i) => {
  const link = linkRow(i + 1, cinema.id, address, fields);
  if (kept === undefined) return { link };
  const { page, summary } = keptPage(link, kept.author, kept.posts);
  return { link: { ...link, ...summary }, page };
});
const pages = saved.flatMap(({ page }) => page ?? []);

beforeEach(() => {
  document.cookie = 'XSRF-TOKEN=token-from-server';
  server.use(sessionHandler({ bootstrapRequired: false, member: anna }).handler);
  syncServer.seed('folder', [cinema]);
  syncServer.seed(
    'link',
    saved.map(({ link }) => link),
  );
});

/** Waits until «Найдено» has these Links, by their titles. */
async function finding(titles: string[]) {
  await waitFor(() => {
    expect(linkRows('Найдено').map((row) => /· (.*?) \|/.exec(row)?.[1])).toEqual(titles);
  });
}

describe('What is found (the rules the server’s search follows too)', () => {
  it.each(cases.cases)('$name', async ({ search, found }) => {
    syncServer.seed('kept_page', pages);
    renderApp('/links');
    await userEvent.type(await screen.findByRole('searchbox', { name: 'Поиск' }), search);

    if (found.length > 0) await finding(found);
    else expect(await screen.findByText('Ничего не нашлось')).toBeInTheDocument();
  });
});

describe('A Link found by its Kept page', () => {
  it('looks as any other found, without the text it was found by', async () => {
    syncServer.seed('kept_page', pages);
    renderApp(searchPath('котелок'));

    await waitFor(() => {
      expect(linkRows('Найдено')).toEqual([
        'web · Что взять в поход | Кино · example.com · 4 поста',
      ]);
    });
  });

  it('is found on a cold start without a connection', async () => {
    syncServer.seed('kept_page', pages);
    const { unmount } = renderApp(searchPath('котелок'));
    await finding(['Что взять в поход']);
    unmount();

    renderApp(searchPath('плед'), { offline: true });

    await finding(['Зелёная миля']);
  });

  it('is never said not to be found while the Kept pages are being read', async () => {
    syncServer.seed('kept_page', pages);
    const { unmount } = renderApp(searchPath('котелок'));
    await finding(['Что взять в поход']);
    unmount();
    const said: string[] = [];
    const stopWatching = watchPage((added) => {
      said.push(...added.map(({ textContent }) => textContent ?? ''));
    });

    renderApp(searchPath('котелок'));
    await finding(['Что взять в поход']);
    stopWatching();

    expect(said.join('\n')).not.toContain('Ничего не нашлось');
  });

  it('is found from when the Kept page comes until it is deleted', async () => {
    renderApp(searchPath('котелок'));
    expect(await screen.findByText('Ничего не нашлось')).toBeInTheDocument();

    syncServer.seed('kept_page', pages);
    await announceChanges();
    await finding(['Что взять в поход']);

    for (const { id } of pages) syncServer.change('kept_page', id, 'deleted');
    await announceChanges();
    expect(await screen.findByText('Ничего не нашлось')).toBeInTheDocument();
  });

  it('is found by the text of parts of any kind, also beside one without a text', async () => {
    syncServer.seed(
      'kept_page',
      pages.slice(0, 1).map((page) => ({
        ...page,
        parts: [{ kind: 'LATER' }, { kind: 'LATER', text: 'Самокат', media: [{}] }],
      })),
    );
    renderApp(searchPath('самокат'));

    await finding(['Что взять в поход']);
  });

  it('is found again coming back from it', async () => {
    syncServer.seed('kept_page', pages);
    renderApp('/links');
    const field = await screen.findByRole('searchbox', { name: 'Поиск' });
    await userEvent.type(field, 'котелок');
    await userEvent.click(await screen.findByRole('link', { name: /Что взять в поход/ }));
    await screen.findByRole('heading', { level: 1, name: 'Что взять в поход' });

    await userEvent.click(backLink());

    expect(await screen.findByRole('searchbox', { name: 'Поиск' })).toHaveValue('котелок');
    await finding(['Что взять в поход']);
  });
});

describe('When the Kept pages can’t be read on the device', () => {
  beforeEach(() => {
    makeUnreadable('kept_page');
    syncServer.seed('kept_page', pages);
  });
  afterEach(() => {
    vi.restoreAllMocks();
  });

  it('the search still finds by what the Links say, and says when nothing is found', async () => {
    renderApp(searchPath('миля'));
    await finding(['Зелёная миля']);

    const field = screen.getByRole('searchbox', { name: 'Поиск' });
    await userEvent.clear(field);
    await userEvent.type(field, 'самокат');

    expect(await screen.findByText('Ничего не нашлось')).toBeInTheDocument();
  });
});
