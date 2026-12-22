import { screen, waitFor, within } from '@testing-library/react';
import userEvent, { type UserEvent } from '@testing-library/user-event';
import { beforeEach, describe, expect, it } from 'vitest';
import { anna, boris, sessionHandler } from '@/test/fixtures';
import { annasFolder, folderRow, lastFolderRow, linkRow, linkRows } from '@/test/links';
import { backLink, navBarButton } from '@/test/navBar';
import { renderApp } from '@/test/renderApp';
import { server } from '@/test/server';
import { reconnect, syncServer } from '@/test/syncServer';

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
      linkRow(5, food.id, 'https://example.com/soup'),
    ]);

    renderApp(folderPath(cinema));

    await waitFor(() => {
      expect(linkRows('Ссылки')).toEqual([
        'instagram · Монтаж | instagram.com',
        'web · https://example.com/a?b=c | example.com',
        'telegram · Канал | t.me',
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

  it.each([
    ['', 'Заполните это поле'],
    ['example.com', 'Нужен адрес сайта, который начинается с http:// или https://'],
    ['ftp://example.com', 'Нужен адрес сайта, который начинается с http:// или https://'],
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

describe('A Link’s screen', () => {
  it('opens from its row: title, note, address, who added it, and «Открыть» for the source', async () => {
    syncServer.seed('folder', [cinema]);
    syncServer.seed('link', [{ ...film, creatorId: boris.id }]);
    const user = userEvent.setup();
    const app = renderApp(folderPath(cinema));

    await user.click(await screen.findByRole('link', { name: /Дюна/ }));

    expect(await screen.findByRole('heading', { level: 1, name: 'Дюна' })).toBeInTheDocument();
    expect(app.location()).toBe(linkPath(film));
    expect(screen.getByRole('textbox', { name: 'Название' })).toHaveValue('Дюна');
    expect(screen.getByRole('textbox', { name: 'Заметка' })).toHaveValue('На выходные');
    expect(screen.getByRole('textbox', { name: 'Адрес' })).toHaveValue('https://youtu.be/film');
    expect(await screen.findByText(/^Добавил Борис, 1 дек\./)).toBeInTheDocument();
    const open = screen.getByRole('link', { name: /Открыть/ });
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
    const address = screen.getByRole('textbox', { name: 'Адрес' });
    await user.clear(address);
    await user.type(address, 'https://example.com/dune{Enter}');

    await waitFor(() => {
      expect(syncServer.operations('link').map(({ fields }) => fields)).toEqual([
        { title: null },
        { note: null },
        { address: 'https://example.com/dune' },
      ]);
    });
    expect(await screen.findByRole('heading', { level: 1, name: 'Ссылка' })).toBeInTheDocument();
  });

  it('refuses an address that isn’t one, keeping what was typed', async () => {
    syncServer.seed('folder', [cinema]);
    syncServer.seed('link', [film]);
    const user = userEvent.setup();
    renderApp(linkPath(film));

    const address = await screen.findByRole('textbox', { name: 'Адрес' });
    await user.clear(address);
    await user.type(address, 'dune{Enter}');

    expect(await screen.findByRole('alert')).toHaveTextContent(
      'Нужен адрес сайта, который начинается с http:// или https://',
    );
    expect(address).toHaveValue('dune');
    expect(screen.getByRole('link', { name: /Открыть/ })).toHaveAttribute('href', film.address);
    expect(syncServer.operations('link')).toEqual([]);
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
      expect(linkRows('Ссылки')[0]).toBe('telegram · https://t.me/kino/9 | t.me');
    });
    await user.click(await screen.findByRole('link', { name: /kino\/9/ }));
    expect(await screen.findByText(/^Добавила Анна/)).toBeInTheDocument();
    await user.type(screen.getByRole('textbox', { name: 'Название' }), 'Канал{Enter}');
    await first.router.navigate(linkPath(old));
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
      expect(linkRows('Найдено')).toEqual(['telegram · Канал | Кино · t.me']);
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
