import { screen, waitFor, within } from '@testing-library/react';
import userEvent, { type UserEvent } from '@testing-library/user-event';
import { http, HttpResponse } from 'msw';
import { beforeEach, describe, expect, it } from 'vitest';
import { anna, boris, sessionHandler } from '@/test/fixtures';
import { annasFolder, folderRow, lastFolderRow, linkRow, linkRows } from '@/test/links';
import { backLink, navBarButton } from '@/test/navBar';
import { upgradeStoreFrom } from '@/test/olderStore';
import { renderApp } from '@/test/renderApp';
import { server } from '@/test/server';
import { announceChanges, reconnect, syncServer } from '@/test/syncServer';

// Links in Folders (spec #235, ticket #262): saving one by its address, its own screen, moving,
// the search, all through the local store and the Outbox. Anna is the Member on this device.

const cinema = folderRow(1, 'Кино');
const food = folderRow(2, 'Еда');
const film = linkRow(1, cinema.id, 'https://youtu.be/film', { title: 'Дюна', note: 'На выходные' });

beforeEach(() => {
  document.cookie = 'XSRF-TOKEN=token-from-server';
  server.use(sessionHandler({ bootstrapRequired: false, member: anna }).handler);
  syncServer.seed('member', [
    { id: anna.id, displayName: 'Анна', grammaticalGender: 'FEMININE' },
    { id: boris.id, displayName: 'Борис', grammaticalGender: 'MASCULINE' },
  ]);
});

const folderPath = (folder: { id: string }) => `/links/folders/${folder.id}`;
const linkPath = (link: { id: string }) => `/links/${link.id}`;

/** Opens «Новая ссылка» with «+» on the screen on show, once its Folders are there. */
async function openSheet(user: UserEvent): Promise<HTMLElement> {
  await screen.findAllByRole('link', { name: /Моё|Кино|Еда|Ссылки/ });
  await user.click(navBarButton('Новая ссылка'));
  return screen.findByRole('dialog', { name: 'Новая ссылка' });
}

/** The Folder «Новая ссылка» offers. */
function offered(sheet: HTMLElement): string | undefined {
  return within(sheet).getByRole<HTMLSelectElement>('combobox', { name: 'Папка' })
    .selectedOptions[0]?.textContent;
}

/** Deletes the Link on show. */
async function deleteLink(user: UserEvent) {
  await user.click(await screen.findByRole('button', { name: 'Удалить ссылку' }));
  const question = await screen.findByRole('dialog', { name: 'Удалить эту ссылку?' });
  await user.click(within(question).getByRole('button', { name: 'Удалить' }));
}

async function saveInto(user: UserEvent, folder: string, address: string) {
  const sheet = await openSheet(user);
  await user.type(within(sheet).getByRole('textbox', { name: 'Адрес' }), address);
  await user.selectOptions(within(sheet).getByRole('combobox', { name: 'Папка' }), folder);
  await user.click(within(sheet).getByRole('button', { name: 'Готово' }));
}

describe('A Folder', () => {
  it('shows its Links newest first: source, title (else note, else address)', async () => {
    syncServer.seed('folder', [cinema, food]);
    syncServer.seed('link', [
      film,
      linkRow(4, cinema.id, 'https://www.instagram.com/reel/a', { note: 'Монтаж' }),
      linkRow(3, cinema.id, 'https://example.com/a?b=c'),
      linkRow(2, cinema.id, 'https://t.me/kino/7', { title: 'Канал' }),
      linkRow(6, cinema.id, 'https://www.threads.net/@olga.hike/post/a', { title: 'Аптечка' }),
      linkRow(5, food.id, 'https://example.com/soup'),
    ]);

    renderApp(folderPath(cinema));

    await waitFor(() => {
      expect(linkRows('Ссылки')).toEqual([
        'threads · Аптечка | Threads',
        'instagram · Монтаж | instagram.com',
        'web · https://example.com/a?b=c | example.com',
        'telegram · Канал | Telegram',
        'youtube · Дюна | youtu.be',
      ]);
    });
    expect(backLink()).toHaveAccessibleName('Ссылки');
  });

  it('says it is empty, and offers itself for a new Link', async () => {
    syncServer.seed('folder', [cinema, food]);
    syncServer.seed('last_folder', [lastFolderRow(food.id)]);
    const user = userEvent.setup();
    renderApp(folderPath(cinema));
    expect(await screen.findByText('В этой папке пока нет ссылок')).toBeInTheDocument();

    expect(offered(await openSheet(user))).toBe('Кино');
  });
});

describe('«Новая ссылка»', () => {
  it('opens without focus in a field, so a phone’s keyboard stays closed', async () => {
    syncServer.seed('folder', [annasFolder]);
    const user = userEvent.setup();
    renderApp('/links');

    expect(await openSheet(user)).toHaveFocus();
  });

  it('needs only an address', async () => {
    syncServer.seed('folder', [annasFolder]);
    const user = userEvent.setup();
    const app = renderApp('/links');

    const sheet = await openSheet(user);
    await user.type(
      within(sheet).getByRole('textbox', { name: 'Адрес' }),
      'https://example.com/film',
    );
    await user.click(within(sheet).getByRole('button', { name: 'Готово' }));

    await waitFor(() => {
      expect(syncServer.operations('link')).toMatchObject([
        {
          op: 'upsert',
          fields: {
            folderId: annasFolder.id,
            address: 'https://example.com/film',
            title: null,
            note: null,
          },
        },
      ]);
    });
    // Only what the Member wrote is sent.
    expect(Object.keys(syncServer.operations('link')[0]?.fields ?? {})).toHaveLength(4);
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument();
    await app.router.navigate(folderPath(annasFolder));
    await waitFor(() => {
      expect(linkRows('Ссылки')).toEqual(['web · https://example.com/film | example.com']);
    });
  });

  it('takes a title and a note', async () => {
    syncServer.seed('folder', [annasFolder]);
    const user = userEvent.setup();
    renderApp('/links');

    const sheet = await openSheet(user);
    await user.type(within(sheet).getByRole('textbox', { name: 'Адрес' }), 'http://example.com');
    await user.type(within(sheet).getByRole('textbox', { name: 'Название' }), ' Дюна ');
    await user.type(within(sheet).getByRole('textbox', { name: 'Заметка' }), 'На выходные');
    await user.click(within(sheet).getByRole('button', { name: 'Готово' }));

    await waitFor(() => {
      expect(syncServer.rows('link')).toMatchObject([
        { address: 'http://example.com', title: 'Дюна', note: 'На выходные' },
      ]);
    });
  });

  it('adds the https:// left out', async () => {
    syncServer.seed('folder', [annasFolder]);
    const user = userEvent.setup();
    renderApp('/links');

    const sheet = await openSheet(user);
    await user.type(within(sheet).getByRole('textbox', { name: 'Адрес' }), 'youtu.be/dune');
    await user.click(within(sheet).getByRole('button', { name: 'Готово' }));

    await waitFor(() => {
      expect(syncServer.rows('link')).toMatchObject([{ address: 'https://youtu.be/dune' }]);
    });
  });

  it.each([
    ['', 'Заполните это поле'],
    ['дюна', 'Нужен адрес сайта, например https://example.com'],
    ['ftp://example.com', 'Нужен адрес сайта, например https://example.com'],
  ])('refuses the address «%s»', async (address, message) => {
    syncServer.seed('folder', [annasFolder]);
    const user = userEvent.setup();
    renderApp('/links');

    const sheet = await openSheet(user);
    const field = within(sheet).getByRole('textbox', { name: 'Адрес' });
    if (address !== '') await user.type(field, address);
    await user.click(within(sheet).getByRole('button', { name: 'Готово' }));

    expect(field).toHaveAccessibleDescription(message);
    expect(screen.getByRole('dialog', { name: 'Новая ссылка' })).toBeInTheDocument();
    expect(syncServer.operations('link')).toEqual([]);
  });

  it('counts an emoji as one character, as the server does', async () => {
    syncServer.seed('folder', [annasFolder]);
    const user = userEvent.setup();
    renderApp('/links');
    const sheet = await openSheet(user);
    await user.type(within(sheet).getByRole('textbox', { name: 'Адрес' }), 'https://example.com');
    const title = within(sheet).getByRole('textbox', { name: 'Название' });
    await user.click(title);
    await user.paste('🎬'.repeat(301));
    const note = within(sheet).getByRole('textbox', { name: 'Заметка' });
    await user.click(note);
    await user.paste('🎬'.repeat(4000));
    await user.click(within(sheet).getByRole('button', { name: 'Готово' }));
    expect(title).toBeInvalid();
    expect(note).toBeValid();

    await user.clear(title);
    await user.click(title);
    await user.paste('🎬'.repeat(300));
    await user.click(within(sheet).getByRole('button', { name: 'Готово' }));

    await waitFor(() => {
      expect(syncServer.rows('link')).toMatchObject([{ title: '🎬'.repeat(300) }]);
    });
  });

  it('with no Folder at all offers to make one, and saves into it', async () => {
    const user = userEvent.setup();
    renderApp('/links');
    await screen.findByText('Папок пока нет');
    await user.click(navBarButton('Новая ссылка'));
    const sheet = await screen.findByRole('dialog', { name: 'Новая ссылка' });
    await user.type(within(sheet).getByRole('textbox', { name: 'Адрес' }), 'https://example.com');
    expect(within(sheet).queryByRole('combobox')).not.toBeInTheDocument();
    await user.click(within(sheet).getByRole('button', { name: 'Готово' }));
    expect(within(sheet).getByRole('alert')).toHaveTextContent('Сначала создайте папку');

    await user.click(within(sheet).getByRole('button', { name: 'Новая папка' }));
    const folderSheet = await screen.findByRole('dialog', { name: 'Новая папка' });
    await user.type(within(folderSheet).getByRole('textbox', { name: 'Название' }), 'Кино');
    await user.click(within(folderSheet).getByRole('button', { name: 'Готово' }));

    const again = await screen.findByRole('dialog', { name: 'Новая ссылка' });
    await waitFor(() => {
      expect(offered(again)).toBe('Кино');
    });
    expect(within(again).queryByRole('alert')).not.toBeInTheDocument();
    await user.click(within(again).getByRole('button', { name: 'Готово' }));

    await waitFor(() => {
      expect(syncServer.rows('link')).toMatchObject([
        { address: 'https://example.com', folderId: syncServer.rows('folder')[0]?.id },
      ]);
    });
  });
});

describe('The Folder offered first', () => {
  it('is the one the server says the Member used last, first in the choice too', async () => {
    syncServer.seed('folder', [annasFolder, cinema, food]);
    syncServer.seed('last_folder', [lastFolderRow(cinema.id)]);
    const user = userEvent.setup();
    renderApp('/links');

    const sheet = await openSheet(user);

    expect(offered(sheet)).toBe('Кино');
    expect(
      within(sheet)
        .getAllByRole('option')
        .map((option) => option.textContent),
    ).toEqual(['Кино', 'Еда', 'Моё']);
  });

  it('is «Моё», also renamed, when that Folder is gone', async () => {
    syncServer.seed('folder', [{ ...annasFolder, name: 'Разное' }, cinema, food]);
    syncServer.seed('last_folder', [lastFolderRow(folderRow(7, 'Старая').id)]);
    const user = userEvent.setup();
    renderApp('/links');

    expect(offered(await openSheet(user))).toBe('Разное');
  });

  it('is the first Folder shown without «Моё», the other Member’s made Shared not counting', async () => {
    const boriss = folderRow(8, 'Моё', { ownerId: boris.id, starting: true });
    syncServer.seed('folder', [boriss, cinema, food]);
    const user = userEvent.setup();
    renderApp('/links');

    expect(offered(await openSheet(user))).toBe('Еда');
  });

  it('is known offline and after a restart offline, a move not counting', async () => {
    syncServer.seed('folder', [annasFolder, cinema, food]);
    syncServer.seed('last_folder', [lastFolderRow(cinema.id)]);
    syncServer.seed('link', [film]);
    const user = userEvent.setup();
    const first = renderApp('/links');
    await screen.findByRole('link', { name: /Моё/ });
    syncServer.goOffline();

    await saveInto(user, 'Еда', 'https://example.com/soup');
    await first.router.navigate(linkPath(film));
    await user.selectOptions(await screen.findByRole('combobox', { name: 'Папка' }), 'Моё');
    first.unmount();

    const second = renderApp('/links', { offline: true });
    expect(offered(await openSheet(user))).toBe('Еда');
    await user.click(screen.getByRole('button', { name: 'Отмена' }));

    // The server's own row takes over once the Link has been sent.
    reconnect();
    await waitFor(() => {
      expect(syncServer.rows('last_folder')).toMatchObject([{ folderId: food.id }]);
    });
    second.unmount();
    renderApp('/links');
    expect(offered(await openSheet(user))).toBe('Еда');
  });
});

describe('The Folder offered, kept offline', () => {
  const soup = 'https://example.com/soup';

  beforeEach(() => {
    syncServer.seed('folder', [annasFolder, cinema, food]);
    syncServer.seed('last_folder', [lastFolderRow(cinema.id)]);
  });

  /** Saves a Link into «Еда» and deletes it again. */
  async function saveAndDelete(user: UserEvent, app: ReturnType<typeof renderApp>) {
    await saveInto(user, 'Еда', soup);
    await app.router.navigate(folderPath(food));
    await user.click(await screen.findByRole('link', { name: /soup/ }));
    await deleteLink(user);
    await screen.findByText('В этой папке пока нет ссылок');
  }

  it('is still the last one once that Link is deleted, after a restart and the sync too', async () => {
    const user = userEvent.setup();
    const first = renderApp('/links');
    await screen.findByRole('link', { name: /Моё/ });
    syncServer.goOffline();
    await saveAndDelete(user, first);
    first.unmount();

    const second = renderApp('/links', { offline: true });
    expect(offered(await openSheet(user))).toBe('Еда');
    await user.click(screen.getByRole('button', { name: 'Отмена' }));

    reconnect();
    await waitFor(() => {
      expect(syncServer.rows('last_folder')).toMatchObject([{ folderId: food.id }]);
    });
    second.unmount();
    renderApp('/links');
    expect(offered(await openSheet(user))).toBe('Еда');
  });

  it('is the last one when the connection goes before the pull', async () => {
    const user = userEvent.setup();
    const first = renderApp('/links');
    await screen.findByRole('link', { name: /Моё/ });
    syncServer.goOffline();
    await saveAndDelete(user, first);
    server.use(http.get('/api/sync/pull', () => HttpResponse.error()));
    reconnect();
    await waitFor(() => {
      expect(syncServer.operations('link')).toHaveLength(2);
    });
    first.unmount();
    syncServer.goOffline();

    renderApp('/links', { offline: true });
    expect(offered(await openSheet(user))).toBe('Еда');
  });

  it('is the unsent one when a pull brings an older one', async () => {
    const user = userEvent.setup();
    const app = renderApp('/links');
    await screen.findByRole('link', { name: /Моё/ });
    const release = syncServer.holdPulls();
    const pulls = syncServer.pulls.length;
    await saveInto(user, 'Моё', 'https://example.com/first');
    // Its pull is on the way when the next Link is saved, and the connection goes.
    await waitFor(() => {
      expect(syncServer.pulls.length).toBeGreaterThan(pulls);
    });
    await saveAndDelete(user, app);
    syncServer.goOffline();
    syncServer.seed('folder', [folderRow(3, 'Новая')]);
    release();
    await app.router.navigate('/links');
    await screen.findByRole('link', { name: /Новая/ });

    expect(syncServer.operations('link')).toHaveLength(1);
    expect(offered(await openSheet(user))).toBe('Еда');
  });

  it('gives way to the server’s first one, and then follows it', async () => {
    syncServer.change('last_folder', lastFolderRow(cinema.id).id, 'deleted');
    const user = userEvent.setup();
    renderApp('/links');
    await screen.findByRole('link', { name: /Моё/ });
    syncServer.goOffline();
    await saveInto(user, 'Еда', soup);
    reconnect();
    await waitFor(() => {
      expect(syncServer.rows('last_folder')).toMatchObject([{ folderId: food.id }]);
    });

    const [last] = syncServer.rows('last_folder');
    syncServer.change('last_folder', last?.id ?? '', { folderId: cinema.id });
    syncServer.seed('folder', [folderRow(3, 'Новая')]);
    await announceChanges();
    await screen.findByRole('link', { name: /Новая/ });

    expect(offered(await openSheet(user))).toBe('Кино');
  });

  it('is the server’s again when the Folder was deleted before the Link arrived', async () => {
    const user = userEvent.setup();
    renderApp('/links');
    await screen.findByRole('link', { name: /Моё/ });
    syncServer.goOffline();
    await saveInto(user, 'Еда', soup);
    // The sheet has closed and shows the Folders again.
    await screen.findByRole('link', { name: /Еда/ });
    syncServer.change('folder', food.id, 'deleted');

    reconnect();

    await waitFor(() => {
      expect(screen.queryByRole('link', { name: /Еда/ })).not.toBeInTheDocument();
    });
    expect(offered(await openSheet(user))).toBe('Кино');
  });

  it('is the server’s again when the server rejects the Link', async () => {
    const user = userEvent.setup();
    renderApp('/links');
    await screen.findByRole('link', { name: /Моё/ });
    syncServer.goOffline();
    await saveInto(user, 'Еда', soup);
    syncServer.rejectWhen(({ table }) => table === 'link');
    syncServer.seed('folder', [folderRow(3, 'Новая')]);

    reconnect();

    // The pull after the rejection has landed.
    await screen.findByRole('link', { name: /Новая/ });
    expect(offered(await openSheet(user))).toBe('Кино');
  });
});

describe('«Новая ссылка» while a pull comes', () => {
  it('keeps the Folder it opened with when another one was used on another device', async () => {
    syncServer.seed('folder', [annasFolder, cinema]);
    const user = userEvent.setup();
    renderApp('/links');
    const sheet = await openSheet(user);
    expect(offered(sheet)).toBe('Моё');

    syncServer.seed('last_folder', [lastFolderRow(cinema.id)]);
    syncServer.seed('folder', [food]);
    await announceChanges();
    await within(sheet).findByRole('option', { name: 'Еда' });

    expect(offered(sheet)).toBe('Моё');
    await user.type(within(sheet).getByRole('textbox', { name: 'Адрес' }), 'https://example.com');
    await user.click(within(sheet).getByRole('button', { name: 'Готово' }));
    await waitFor(() => {
      expect(syncServer.rows('link')).toMatchObject([{ folderId: annasFolder.id }]);
    });
  });

  it('asks for a Folder when the one it opened with is gone', async () => {
    syncServer.seed('folder', [annasFolder, cinema]);
    const user = userEvent.setup();
    renderApp('/links');
    const sheet = await openSheet(user);
    await user.type(within(sheet).getByRole('textbox', { name: 'Адрес' }), 'https://example.com');

    syncServer.change('folder', annasFolder.id, 'deleted');
    await announceChanges();

    await waitFor(() => {
      expect(offered(sheet)).toBe('Выберите папку');
    });
    await user.click(within(sheet).getByRole('button', { name: 'Готово' }));
    expect(within(sheet).getByRole('alert')).toHaveTextContent('Выберите папку');
    expect(syncServer.operations('link')).toEqual([]);

    await user.selectOptions(within(sheet).getByRole('combobox', { name: 'Папка' }), 'Кино');
    expect(within(sheet).queryByRole('alert')).not.toBeInTheDocument();
    await user.click(within(sheet).getByRole('button', { name: 'Готово' }));
    await waitFor(() => {
      expect(syncServer.rows('link')).toMatchObject([{ folderId: cinema.id }]);
    });
  });
});

describe('A Link’s screen', () => {
  it('opens from its row: title, note, who added it, and «Открыть» for the source', async () => {
    syncServer.seed('folder', [cinema]);
    syncServer.seed('link', [{ ...film, creatorId: boris.id }]);
    const user = userEvent.setup();
    const app = renderApp(folderPath(cinema));

    await user.click(await screen.findByRole('link', { name: /Дюна/ }));

    expect(await screen.findByRole('heading', { level: 1, name: 'Дюна' })).toBeInTheDocument();
    expect(app.location()).toBe(linkPath(film));
    expect(screen.getByRole('textbox', { name: 'Название' })).toHaveValue('Дюна');
    expect(screen.getByRole('textbox', { name: 'Заметка' })).toHaveValue('На выходные');
    expect(screen.queryByRole('textbox', { name: 'Адрес' })).not.toBeInTheDocument();
    expect(await screen.findByText(/^Добавил Борис, 1 дек\./)).toBeInTheDocument();
    const open = screen.getByRole('link', { name: /Открыть.*youtu\.be/ });
    expect(open).toHaveAttribute('href', 'https://youtu.be/film');
    expect(open).toHaveAttribute('target', '_blank');
    expect(backLink()).toHaveAccessibleName('Кино');
  });

  it('saves each field on its own; an emptied title and note go', async () => {
    syncServer.seed('folder', [cinema]);
    syncServer.seed('link', [film]);
    const user = userEvent.setup();
    renderApp(linkPath(film));

    await user.clear(await screen.findByRole('textbox', { name: 'Название' }));
    await user.clear(screen.getByRole('textbox', { name: 'Заметка' }));
    await user.tab();

    await waitFor(() => {
      expect(syncServer.operations('link').map(({ fields }) => fields)).toEqual([
        { title: null },
        { note: null },
      ]);
    });
    expect(await screen.findByRole('heading', { level: 1, name: 'Ссылка' })).toBeInTheDocument();
  });

  it('keeps its address when an older version of the app changed it, and saves what came after', async () => {
    syncServer.seed('folder', [cinema]);
    syncServer.seed('link', [film]);
    syncServer.rejectWhen(({ table, fields }) =>
      table === 'link' && fields !== undefined && 'address' in fields
        ? { code: 'link.address_immutable' }
        : false,
    );
    // What it kept offline.
    await upgradeStoreFrom(24, async (older) => {
      await older.table('meta').bulkPut([
        { key: 'version', value: 1 },
        { key: 'tables', value: ['folder', 'link'] },
      ]);
      await older.table('folder').put(cinema);
      await older
        .table('link')
        .put({ ...film, address: 'https://example.com/dune', title: 'Дюна 2' });
      await older.table('outbox').bulkAdd(
        [{ address: 'https://example.com/dune' }, { title: 'Дюна 2' }].map((fields) => ({
          table: 'link',
          id: film.id,
          op: 'upsert',
          fields,
        })),
      );
    });

    renderApp(linkPath(film));

    expect(await screen.findByRole('alert')).toHaveTextContent(
      'Не удалось сохранить: адрес ссылки не меняется, удалите её и добавьте новую',
    );
    await waitFor(() => {
      expect(syncServer.rows('link')).toMatchObject([{ address: film.address, title: 'Дюна 2' }]);
    });
    await waitFor(() => {
      expect(screen.getByRole('link', { name: /Открыть/ })).toHaveAttribute('href', film.address);
    });
    expect(screen.getByRole('heading', { level: 1, name: 'Дюна 2' })).toBeInTheDocument();
  });

  it('deletes the Link after asking, and goes back to its Folder', async () => {
    syncServer.seed('folder', [cinema]);
    syncServer.seed('link', [film]);
    const user = userEvent.setup();
    const app = renderApp(linkPath(film));

    await user.click(await screen.findByRole('button', { name: 'Удалить ссылку' }));
    await user.click(
      within(await screen.findByRole('dialog', { name: 'Удалить эту ссылку?' })).getByRole(
        'button',
        { name: 'Удалить' },
      ),
    );

    expect(app.location()).toBe(folderPath(cinema));
    await waitFor(() => {
      expect(syncServer.rows('link')).toEqual([]);
    });
  });

  it('says so for a Link that isn’t there', async () => {
    syncServer.seed('folder', [cinema]);
    renderApp(linkPath(film));

    expect(await screen.findByText('Такой ссылки нет')).toBeInTheDocument();
    expect(backLink()).toHaveAccessibleName('Ссылки');
  });
});

describe('Moving a Link', () => {
  /** The Folders a Link's «Папка» offers. */
  async function targets(): Promise<(string | null)[]> {
    const folder = await screen.findByRole('combobox', { name: 'Папка' });
    return within(folder)
      .getAllByRole('option')
      .map((option) => option.textContent);
  }

  it('puts it into the Folder chosen, where its back goes then', async () => {
    syncServer.seed('folder', [annasFolder, cinema, food]);
    syncServer.seed('link', [film]);
    const user = userEvent.setup();
    renderApp(linkPath(film));
    expect(await targets()).toEqual(['Еда', 'Кино', 'Моё']);

    await user.selectOptions(screen.getByRole('combobox', { name: 'Папка' }), 'Моё');

    await waitFor(() => {
      expect(syncServer.operations('link')).toEqual([
        { table: 'link', id: film.id, op: 'upsert', fields: { folderId: annasFolder.id } },
      ]);
    });
    await waitFor(() => {
      expect(backLink()).toHaveAccessibleName('Моё');
    });
  });

  it('doesn’t offer a Private Folder for the other Member’s Link in a Shared one', async () => {
    syncServer.seed('folder', [annasFolder, cinema, food]);
    syncServer.seed('link', [{ ...film, creatorId: boris.id }]);
    renderApp(linkPath(film));

    expect(await targets()).toEqual(['Еда', 'Кино']);
  });

  it('offers every Folder for the other Member’s Link in the Member’s own Private one', async () => {
    const mine = folderRow(5, 'Личное', { visibility: 'PRIVATE' });
    syncServer.seed('folder', [annasFolder, mine, food]);
    syncServer.seed('link', [{ ...film, folderId: mine.id, creatorId: boris.id }]);
    renderApp(linkPath(film));

    expect(await targets()).toEqual(['Еда', 'Личное', 'Моё']);
  });

  it('refused by the server says why', async () => {
    syncServer.seed('folder', [annasFolder, cinema, food]);
    syncServer.seed('link', [film]);
    syncServer.rejectWhen((operation) =>
      operation.table === 'link' ? { code: 'link.creator_only_to_private' } : false,
    );
    const user = userEvent.setup();
    renderApp(linkPath(film));

    await user.selectOptions(await screen.findByRole('combobox', { name: 'Папка' }), 'Моё');

    expect(await screen.findByRole('alert')).toHaveTextContent(
      'Не удалось сохранить: чужую ссылку нельзя перенести из общей папки в личную',
    );
  });
});

describe('The search', () => {
  const tree = linkRow(2, food.id, 'https://shop.example/ELKA', { title: 'Зелёная миля' });
  const scarf = linkRow(3, annasFolder.id, 'https://example.com/3', { note: 'Зеленый шарф' });

  beforeEach(() => {
    syncServer.seed('folder', [annasFolder, cinema, food]);
    syncServer.seed('link', [film, tree, scarf]);
  });

  async function search(user: UserEvent, text: string) {
    const field = await screen.findByRole('searchbox', { name: 'Поиск' });
    await user.clear(field);
    await user.type(field, text);
  }

  it('finds Links by title, note and address, ignoring case and ё/е, naming the Folder', async () => {
    const user = userEvent.setup();
    renderApp('/links');

    await search(user, ' ЗЕЛЕН');
    await waitFor(() => {
      expect(linkRows('Найдено')).toEqual([
        'web · Зеленый шарф | Моё · example.com',
        'web · Зелёная миля | Еда · shop.example',
      ]);
    });
    expect(screen.queryByRole('region', { name: 'Папки' })).not.toBeInTheDocument();
    await search(user, 'зелён');
    await waitFor(() => {
      expect(linkRows('Найдено')).toHaveLength(2);
    });
    // ё as a Mac's file names have it: е with a combining diaeresis.
    await search(user, 'зеле\u0308н');
    await waitFor(() => {
      expect(linkRows('Найдено')).toHaveLength(2);
    });
    await search(user, 'elka');
    await waitFor(() => {
      expect(linkRows('Найдено')).toEqual(['web · Зелёная миля | Еда · shop.example']);
    });
    await search(user, 'выходные');
    await waitFor(() => {
      expect(linkRows('Найдено')).toEqual(['youtube · Дюна | Кино · youtu.be']);
    });
  });

  it('says when nothing is found, and cleared shows the Folders again', async () => {
    const user = userEvent.setup();
    renderApp('/links');

    await search(user, 'поезд');
    expect(await screen.findByText('Ничего не нашлось')).toBeInTheDocument();
    await user.click(screen.getByRole('button', { name: 'Очистить «Поиск»' }));

    expect(await screen.findByRole('region', { name: 'Папки' })).toBeInTheDocument();
    expect(screen.getByRole('searchbox', { name: 'Поиск' })).toHaveFocus();
  });

  it('is still there coming back from a Link it found', async () => {
    const user = userEvent.setup();
    renderApp('/links');
    await search(user, 'миля');
    await user.click(await screen.findByRole('link', { name: /Зелёная миля/ }));
    await screen.findByRole('heading', { level: 1, name: 'Зелёная миля' });

    expect(backLink()).toHaveAccessibleName('Ссылки');
    await user.click(backLink());

    expect(await screen.findByRole('searchbox', { name: 'Поиск' })).toHaveValue('миля');
    expect(linkRows('Найдено')).toHaveLength(1);
  });
});

describe('Offline', () => {
  it('saves, edits, finds and deletes, keeps it over a restart, and sends it all later', async () => {
    const old = linkRow(2, cinema.id, 'https://example.com/old', { title: 'Старая' });
    syncServer.seed('folder', [cinema]);
    syncServer.seed('link', [film, old]);
    const user = userEvent.setup();
    const first = renderApp(folderPath(cinema));
    await screen.findByRole('link', { name: /Дюна/ });
    syncServer.goOffline();

    await saveInto(user, 'Кино', 'https://t.me/kino/9');
    // Newest first, and Anna's, before the server has seen it.
    await waitFor(() => {
      expect(linkRows('Ссылки')[0]).toBe('telegram · https://t.me/kino/9 | Telegram');
    });
    await user.click(await screen.findByRole('link', { name: /kino\/9/ }));
    expect(await screen.findByText(/^Добавила Анна/)).toBeInTheDocument();
    await user.type(screen.getByRole('textbox', { name: 'Название' }), 'Канал{Enter}');
    await first.router.navigate(linkPath(old));
    await screen.findByRole('heading', { level: 1, name: 'Старая' });
    await user.click(await screen.findByRole('button', { name: 'Удалить ссылку' }));
    await user.click(
      within(await screen.findByRole('dialog', { name: 'Удалить эту ссылку?' })).getByRole(
        'button',
        { name: 'Удалить' },
      ),
    );
    await waitFor(() => {
      expect(linkRows('Ссылки')).toHaveLength(2);
    });
    first.unmount();

    renderApp('/links?q=канал', { offline: true });
    await waitFor(() => {
      expect(linkRows('Найдено')).toEqual(['telegram · Канал | Кино · Telegram']);
    });
    expect(syncServer.operations('link')).toEqual([]);

    reconnect();
    await waitFor(() => {
      expect(
        syncServer
          .rows('link')
          .map(({ title }) => title)
          .sort(),
      ).toEqual(['Дюна', 'Канал']);
    });
  });

  it('keeps both changes when another device changed another field meanwhile', async () => {
    syncServer.seed('folder', [cinema]);
    syncServer.seed('link', [film]);
    const user = userEvent.setup();
    renderApp(linkPath(film));
    const title = await screen.findByRole('textbox', { name: 'Название' });
    syncServer.goOffline();
    await user.type(title, ' 2{Enter}');
    syncServer.change('link', film.id, { note: 'В субботу' });

    reconnect();

    await waitFor(() => {
      expect(syncServer.row('link', film.id)).toMatchObject({
        title: 'Дюна 2',
        note: 'В субботу',
      });
    });
    await waitFor(() => {
      expect(screen.getByRole('textbox', { name: 'Заметка' })).toHaveValue('В субботу');
    });
    expect(title).toHaveValue('Дюна 2');
  });

  it('a Link deleted on another device stays deleted', async () => {
    syncServer.seed('folder', [cinema]);
    syncServer.seed('link', [film]);
    const user = userEvent.setup();
    renderApp(linkPath(film));
    const title = await screen.findByRole('textbox', { name: 'Название' });
    syncServer.goOffline();
    await user.type(title, ' 2{Enter}');
    syncServer.change('link', film.id, 'deleted');

    reconnect();

    expect(await screen.findByText('Такой ссылки нет')).toBeInTheDocument();
    expect(syncServer.rows('link')).toEqual([]);
  });
});
