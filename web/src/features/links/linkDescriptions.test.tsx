import { screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { beforeEach, describe, expect, it } from 'vitest';
import { anna, sessionHandler } from '@/test/fixtures';
import { folderRow, linkRow, linkRows } from '@/test/links';
import { renderApp } from '@/test/renderApp';
import { server } from '@/test/server';
import { announceChanges, reconnect, syncServer } from '@/test/syncServer';

// A Link's description (spec #279, ticket #281): what its page or post says beyond its title, or
// what a Member wrote instead, on its row, its screen and in the search. The posts are made up.

const cinema = folderRow(1, 'Кухня');
const TEXT = 'Кухня Пример: Сырники за 15 минут\nТворог, яйцо, мука\n\nЖарить на среднем огне';
/** What a row shows of it, under the page's title. */
const AFTER_TITLE = 'Творог, яйцо, мука\n\nЖарить на среднем огне';
const post = linkRow(2, cinema.id, 'https://www.instagram.com/p/abc/', {
  pageTitle: 'Сырники за 15 минут…',
  pageDescription: TEXT,
  note: 'На завтрак',
});
const texts = { pageTitle: post.pageTitle, pageDescription: TEXT };
const bare = linkRow(1, cinema.id, 'https://example.com/a', { title: 'Чай' });

beforeEach(() => {
  document.cookie = 'XSRF-TOKEN=token-from-server';
  server.use(sessionHandler({ bootstrapRequired: false, member: anna }).handler);
  syncServer.seed('folder', [cinema]);
});

describe('A Link’s description', () => {
  it('is one line of its row, between the title and the source; a row without one has none', async () => {
    syncServer.seed('link', [bare, { ...post, pageDescription: null }]);
    renderApp(`/links/folders/${cinema.id}`);
    await screen.findByRole('link', { name: /^Сырники/ });
    expect(linkRows('Ссылки')).toEqual([
      'instagram · Сырники за 15 минут… | instagram.com',
      'web · Чай | example.com',
    ]);

    syncServer.change('link', post.id, { pageDescription: TEXT });
    await announceChanges();

    await waitFor(() => {
      expect(linkRows('Ссылки')).toEqual([
        `instagram · Сырники за 15 минут… | ${AFTER_TITLE} | instagram.com`,
        'web · Чай | example.com',
      ]);
    });
  });

  it('is shown from its start on a row when a Member wrote it or the title; none when the title says it all', async () => {
    const own = 'Сырники за 15 минут, наши';
    syncServer.seed('link', [
      {
        ...linkRow(1, cinema.id, 'https://example.com/a'),
        ...texts,
        title: 'Сырники за 15 минут…',
      },
      { ...linkRow(2, cinema.id, 'https://example.com/b'), ...texts, description: own },
      {
        ...linkRow(3, cinema.id, 'https://example.com/c'),
        pageTitle: 'Сырники',
        pageDescription: 'Кухня Пример: ✨\nСырники',
      },
    ]);
    renderApp(`/links/folders/${cinema.id}`);
    await screen.findAllByRole('link', { name: /^Сырники/ });

    expect(linkRows('Ссылки')).toEqual([
      'web · Сырники | example.com',
      `web · Сырники за 15 минут… | ${own} | example.com`,
      `web · Сырники за 15 минут… | ${TEXT} | example.com`,
    ]);
  });

  it('is whole on the Link’s screen, between «Название» and «Заметка», each named on screen', async () => {
    syncServer.seed('link', [post]);
    renderApp(`/links/${post.id}`);

    const description = await screen.findByRole('textbox', { name: 'Описание' });

    expect(description).toHaveValue(TEXT);
    expect(screen.getAllByRole('textbox').map((field) => field.getAttribute('name'))).toEqual([
      'title',
      'description',
      'note',
    ]);
    expect(screen.getByRole('textbox', { name: 'Заметка' })).toHaveValue('На завтрак');
    expect(screen.getByText('Описание')).toBeVisible();
    expect(screen.getByText('Заметка')).toBeVisible();
  });

  it('is on the screen of a Link without one, empty; not of a video from a phone', async () => {
    const video = { ...linkRow(3, cinema.id, ''), address: null, videoId: 'b1', videoSize: 9 };
    syncServer.seed('link', [bare, video]);
    const { unmount } = renderApp(`/links/${bare.id}`);
    expect(await screen.findByRole('textbox', { name: 'Описание' })).toHaveValue('');
    unmount();

    renderApp(`/links/${video.id}`);
    const title = await screen.findByRole('textbox', { name: 'Название' });
    expect(title).toHaveValue('');
    expect(title).toHaveAttribute('placeholder', 'Видео');
    expect(screen.queryByRole('textbox', { name: 'Описание' })).toBeNull();
  });

  it('is found by any of its words, the Members’ own instead of the page’s', async () => {
    const own = linkRow(3, cinema.id, 'https://example.com/b', {
      title: 'Пирог',
      description: 'К чаю',
      pageDescription: 'Жарить не нужно',
    });
    syncServer.seed('link', [bare, post, own]);
    const user = userEvent.setup();
    renderApp('/links');
    await screen.findByRole('link', { name: /^Кухня/ });
    const search = screen.getByRole('searchbox');

    await user.type(search, 'жарить');
    await waitFor(() => {
      expect(linkRows('Найдено')).toEqual([
        `instagram · Сырники за 15 минут… | ${AFTER_TITLE} | Кухня · instagram.com`,
      ]);
    });

    await user.clear(search);
    await user.type(search, 'к чаю');
    await waitFor(() => {
      expect(linkRows('Найдено')).toEqual(['web · Пирог | К чаю | Кухня · example.com']);
    });
  });
});

describe('Editing the title and description', () => {
  const field = (name: string) => screen.findByRole('textbox', { name });
  const title = () => field('Название');
  const description = () => field('Описание');
  /** What the pushes changed, in order. */
  const pushed = () => syncServer.operations('link').map(({ fields }) => fields);

  it('starts from the source’s text, and what a Member makes of it is their own', async () => {
    syncServer.seed('link', [post]);
    const user = userEvent.setup();
    renderApp(`/links/${post.id}`);
    expect(await title()).toHaveValue('Сырники за 15 минут…');

    await user.type(await title(), '!{Enter}');
    await user.type(await description(), '\nС вареньем');
    await user.tab();

    await waitFor(() => {
      expect(syncServer.row('link', post.id)).toMatchObject({
        title: 'Сырники за 15 минут…!',
        description: `${TEXT}\nС вареньем`,
        pageTitle: 'Сырники за 15 минут…',
        pageDescription: TEXT,
      });
    });
    expect(
      await screen.findByRole('heading', { level: 1, name: 'Сырники за 15 минут…!' }),
    ).toBeInTheDocument();
  });

  it('cleared, shows the source’s text again; without one it stays empty', async () => {
    const own = { title: 'Завтрак', description: 'Наше' };
    syncServer.seed('link', [
      { ...post, ...own },
      { ...bare, ...own },
    ]);
    const user = userEvent.setup();
    const { unmount } = renderApp(`/links/${post.id}`);

    await user.clear(await title());
    await user.clear(await description());
    await user.tab();

    await waitFor(() => {
      expect(pushed()).toEqual([{ title: null }, { description: null }]);
    });
    await waitFor(async () => {
      expect(await title()).toHaveValue('Сырники за 15 минут…');
      expect(await description()).toHaveValue(TEXT);
    });
    unmount();

    renderApp(`/links/${bare.id}`);
    await user.clear(await title());
    await user.clear(await description());
    await user.tab();
    await waitFor(() => {
      expect(pushed().slice(2)).toEqual([{ title: null }, { description: null }]);
    });
    await waitFor(async () => {
      expect(await title()).toHaveValue('');
      expect(await description()).toHaveValue('');
    });
  });

  it('works offline: a cleared text gives way to the source’s, a written one is sent later', async () => {
    syncServer.seed('link', [{ ...post, title: 'Завтрак' }]);
    const user = userEvent.setup();
    renderApp(`/links/${post.id}`);
    await title();
    syncServer.goOffline();

    await user.clear(await title());
    await user.clear(await description());
    await user.type(await description(), 'Наше');
    await user.tab();

    await waitFor(async () => {
      expect(await title()).toHaveValue('Сырники за 15 минут…');
    });
    expect(await description()).toHaveValue('Наше');
    // Meanwhile the server reads the page again.
    syncServer.change('link', post.id, { pageDescription: 'Другое' });
    reconnect();

    await waitFor(() => {
      expect(syncServer.row('link', post.id)).toMatchObject({
        title: null,
        description: 'Наше',
        pageDescription: 'Другое',
      });
    });
    expect(await description()).toHaveValue('Наше');
  });

  it('left unchanged sends nothing; written back as the source has it, it is nobody’s own', async () => {
    syncServer.seed('link', [{ ...post, title: 'Завтрак' }]);
    const user = userEvent.setup();
    renderApp(`/links/${post.id}`);

    await user.click(await title());
    await user.click(await description());
    await user.type(await description(), '  ');
    await user.clear(await title());
    await user.type(await title(), ' Сырники за 15 минут… {Enter}');

    await waitFor(() => {
      expect(pushed()).toEqual([{ title: null }]);
    });
    await waitFor(async () => {
      expect(await title()).toHaveValue('Сырники за 15 минут…');
      expect(await description()).toHaveValue(TEXT);
    });
  });

  it('shows the source’s text once it arrives, but not in place of what is being typed', async () => {
    syncServer.seed('link', [{ ...post, pageTitle: null, pageDescription: null }]);
    const user = userEvent.setup();
    renderApp(`/links/${post.id}`);
    // In the field, nothing typed yet.
    await user.click(await title());

    syncServer.change('link', post.id, {
      pageTitle: 'Сырники за 15 минут…',
      pageDescription: TEXT,
    });
    await announceChanges();

    await waitFor(async () => {
      expect(await description()).toHaveValue(TEXT);
    });
    expect(await title()).toHaveValue('Сырники за 15 минут…');

    // Left as it is, nothing is the Member's own.
    await user.tab();

    await user.type(await description(), '!');
    syncServer.change('link', post.id, { pageTitle: 'Сырники', pageDescription: 'Другое' });
    await announceChanges();
    await waitFor(async () => {
      expect(await title()).toHaveValue('Сырники');
    });
    expect(await description()).toHaveValue(`${TEXT}!`);
    expect(pushed()).toEqual([]);

    await user.tab();
    await waitFor(() => {
      expect(pushed()).toEqual([{ description: `${TEXT}!` }]);
    });
  });

  it('takes 300 characters of title and 4000 of description, and says so under the fields', async () => {
    syncServer.seed('link', [bare]);
    const user = userEvent.setup();
    renderApp(`/links/${bare.id}`);

    await user.clear(await title());
    await user.click(await title());
    await user.paste('я'.repeat(301));
    await user.click(await description());
    await user.paste('я'.repeat(4001));
    await user.tab();

    expect(await screen.findByText('Слишком длинно')).toBeInTheDocument();
    expect(await title()).toBeInvalid();
    expect(await description()).toBeInvalid();
    expect(pushed()).toEqual([]);

    await user.type(await description(), '{Backspace}');
    await user.tab();
    await waitFor(() => {
      expect(pushed()).toEqual([{ description: 'я'.repeat(4000) }]);
    });
  });
});
