import { screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { beforeEach, describe, expect, it } from 'vitest';
import { anna, boris, moduleChoiceRow, sessionHandler } from '@/test/fixtures';
import { homeChoiceSwitch, moduleLabels, moduleTile } from '@/test/home';
import { annasFolder, folderPinRow, folderRow, folderRows, linkRow } from '@/test/links';
import { backLink, openMoreMenu, pickFromMoreMenu } from '@/test/navBar';
import { upgradeStoreFrom } from '@/test/olderStore';
import { renderApp } from '@/test/renderApp';
import { server } from '@/test/server';
import { reconnect, syncServer } from '@/test/syncServer';

// Folders on «Ссылки» (spec #235, ticket #262): Private or Shared, pinned per Member, written
// through the Outbox, so everything works offline. Anna is the Member on this device.

const cinema = folderRow(1, 'Кино', { icon: 'star', iconColor: 'red' });
const food = folderRow(2, 'Еда', { ownerId: boris.id });
const film = linkRow(1, cinema.id, 'https://youtu.be/film', { title: 'Дюна' });

beforeEach(() => {
  document.cookie = 'XSRF-TOKEN=token-from-server';
  server.use(sessionHandler({ bootstrapRequired: false, member: anna }).handler);
});

describe('The Module «Ссылки»', () => {
  it('is a trial: no tile until the Member turns it on, then it opens «Ссылки»', async () => {
    const user = userEvent.setup();
    const app = renderApp('/');
    expect(await moduleLabels()).not.toContain('Ссылки');

    await app.router.navigate('/settings/modules');
    const links = await homeChoiceSwitch('Ссылки');
    expect(links).not.toBeChecked();
    expect(links).toHaveAccessibleDescription('Пробуем');
    await user.click(links);
    await waitFor(() => {
      expect(syncServer.operations('module_choice')).toEqual([
        {
          table: 'module_choice',
          id: moduleChoiceRow('links', {}).id,
          op: 'upsert',
          fields: { module: 'links', shown: true },
        },
      ]);
    });
    await app.router.navigate('/');
    await screen.findByRole('heading', { level: 1, name: 'Семья' });
    await user.click(await moduleTile('Ссылки'));

    expect(await screen.findByRole('heading', { level: 1, name: 'Ссылки' })).toBeInTheDocument();
    expect(app.location()).toBe('/links');
    expect(backLink()).toHaveAccessibleName('Семья');
  });
});

describe('«Ссылки»', () => {
  it('shows the pinned Folders first, then the others, each by name with its Visibility and Links', async () => {
    syncServer.seed('folder', [cinema, food, annasFolder, folderRow(3, 'Ёлка')]);
    syncServer.seed('link', [film, linkRow(2, cinema.id, 'https://example.com')]);
    syncServer.seed('folder_pin', [folderPinRow(1, food.id), folderPinRow(2, cinema.id)]);

    renderApp('/links');

    await waitFor(() => {
      expect(folderRows('Закреплённые')).toEqual([
        'bookmark/indigo+shared · Еда, Общая0',
        'star/red+shared · Кино, Общая2',
      ]);
    });
    expect(folderRows('Папки')).toEqual([
      'bookmark/indigo+shared · Ёлка, Общая0',
      'bookmark/indigo+private · Моё, Личная0',
    ]);
  });

  it('has no «Закреплённые» without Pins, a Pin of a Folder this Member doesn’t see included', async () => {
    syncServer.seed('folder', [annasFolder]);
    syncServer.seed('folder_pin', [folderPinRow(1, food.id)]);

    renderApp('/links');

    expect(await screen.findByRole('link', { name: /Моё/ })).toBeInTheDocument();
    expect(screen.queryByRole('region', { name: 'Закреплённые' })).not.toBeInTheDocument();
  });

  it('says so without any Folder, and offers to make one', async () => {
    const user = userEvent.setup();
    renderApp('/links');

    expect(await screen.findByText('Папок пока нет')).toBeInTheDocument();
    await user.click(screen.getByRole('button', { name: 'Новая папка' }));
    expect(await screen.findByRole('dialog', { name: 'Новая папка' })).toBeInTheDocument();
  });

  it('waits for the first pull instead of saying there are no Folders', async () => {
    syncServer.seed('folder', [cinema]);
    const release = syncServer.holdPulls();
    renderApp('/links');
    await screen.findByRole('heading', { level: 1, name: 'Ссылки' });
    await waitFor(() => {
      expect(syncServer.pulls).toHaveLength(1);
    });
    // Let the screen read the store as it is before the pull.
    await new Promise((resolve) => setTimeout(resolve, 50));
    expect(screen.queryByText('Папок пока нет')).not.toBeInTheDocument();
    expect(screen.getByText('Загрузка…')).toBeInTheDocument();

    release();
    expect(await screen.findByRole('link', { name: /Кино/ })).toBeInTheDocument();
  });
});

describe('«Новая папка»', () => {
  it('makes a Folder with a name, an icon and a Visibility', async () => {
    syncServer.seed('folder', [annasFolder]);
    const user = userEvent.setup();
    renderApp('/links');

    await user.click(await screen.findByRole('button', { name: 'Новая папка' }));
    const sheet = await screen.findByRole('dialog', { name: 'Новая папка' });
    // Not a field: a phone's keyboard stays closed until one is tapped.
    expect(sheet).toHaveFocus();
    await user.type(within(sheet).getByRole('textbox', { name: 'Название' }), ' Кино ');
    await user.click(within(sheet).getByRole('radio', { name: 'Общая' }));
    await user.click(within(sheet).getByRole('button', { name: 'Иконка' }));
    await user.click(await screen.findByRole('radio', { name: 'Звезда' }));
    await user.click(
      within(screen.getByRole('dialog', { name: 'Иконка' })).getByRole('button', {
        name: 'Готово',
      }),
    );
    await user.click(within(sheet).getByRole('button', { name: 'Готово' }));

    await waitFor(() => {
      expect(syncServer.operations('folder')).toMatchObject([
        { op: 'upsert', fields: { name: 'Кино', visibility: 'SHARED', icon: 'star' } },
      ]);
    });
    expect(syncServer.operations('folder')[0]?.fields).not.toHaveProperty('iconColor');
    expect(folderRows('Папки')).toContain('star/indigo+shared · Кино, Общая0');
  });

  it('makes a Private Folder unless «Общая» is chosen', async () => {
    syncServer.seed('folder', [annasFolder]);
    const user = userEvent.setup();
    renderApp('/links');

    await user.click(await screen.findByRole('button', { name: 'Новая папка' }));
    const sheet = await screen.findByRole('dialog', { name: 'Новая папка' });
    expect(within(sheet).getByRole('radio', { name: 'Личная' })).toBeChecked();
    await user.type(within(sheet).getByRole('textbox', { name: 'Название' }), 'Кино');
    await user.click(within(sheet).getByRole('button', { name: 'Готово' }));

    await waitFor(() => {
      expect(syncServer.operations('folder')).toMatchObject([
        { op: 'upsert', fields: { name: 'Кино', visibility: 'PRIVATE' } },
      ]);
    });
  });

  it('needs a name', async () => {
    syncServer.seed('folder', [annasFolder]);
    const user = userEvent.setup();
    renderApp('/links');

    await user.click(await screen.findByRole('button', { name: 'Новая папка' }));
    await user.click(await screen.findByRole('button', { name: 'Готово' }));

    expect(screen.getByRole('textbox', { name: 'Название' })).toHaveAccessibleDescription(
      'Заполните это поле',
    );
    expect(syncServer.operations('folder')).toEqual([]);
  });
});

describe('Pinning a Folder', () => {
  it('from its «⋯» shows it in «Закреплённые»', async () => {
    syncServer.seed('folder', [cinema, annasFolder]);
    const user = userEvent.setup();
    const app = renderApp(`/links/folders/${cinema.id}`);
    await screen.findByRole('heading', { level: 1, name: 'Кино' });

    await pickFromMoreMenu(user, 'Закрепить');
    await waitFor(() => {
      expect(syncServer.operations('folder_pin')).toMatchObject([
        { op: 'upsert', fields: { folderId: cinema.id } },
      ]);
    });
    await app.router.navigate('/links');
    await waitFor(() => {
      expect(folderRows('Закреплённые')).toEqual(['star/red+shared · Кино, Общая0']);
    });
  });

  it('is undone by «Открепить», deleting every Pin of it (two devices may have pinned it)', async () => {
    syncServer.seed('folder', [cinema, food]);
    syncServer.seed(
      'folder_pin',
      [1, 2].map((n) => folderPinRow(n, cinema.id)),
    );
    syncServer.seed('folder_pin', [folderPinRow(3, food.id)]);
    const user = userEvent.setup();
    renderApp(`/links/folders/${cinema.id}`);
    await screen.findByRole('heading', { level: 1, name: 'Кино' });

    await pickFromMoreMenu(user, 'Открепить');

    await waitFor(() => {
      expect(syncServer.rows('folder_pin')).toEqual([folderPinRow(3, food.id)]);
    });
  });

  it('puts nothing on Home', async () => {
    syncServer.seed('folder', [cinema]);
    syncServer.seed('folder_pin', [folderPinRow(1, cinema.id)]);
    const app = renderApp('/links');
    await screen.findByRole('region', { name: 'Закреплённые' });

    await app.router.navigate('/');
    await screen.findByRole('heading', { level: 1, name: 'Семья' });

    const pinned = await screen.findByRole('region', { name: 'Закреплённые' });
    // Its hint for no pinned List: the block is read, and the Folder isn't in it.
    expect(
      await within(pinned).findByText('Закрепите список через «⋯», чтобы он был здесь'),
    ).toBeInTheDocument();
    expect(within(pinned).queryByRole('link', { name: /Кино/ })).not.toBeInTheDocument();
  });

  it('comes back when the other Member makes the Folder Shared again', async () => {
    const link = linkRow(1, food.id, 'https://example.com/soup');
    syncServer.seed('folder', [food, annasFolder]);
    syncServer.seed('link', [link]);
    syncServer.seed('folder_pin', [folderPinRow(1, food.id)]);
    renderApp('/links');
    await screen.findByRole('region', { name: 'Закреплённые' });

    syncServer.change('folder', food.id, 'hidden');
    syncServer.change('link', link.id, 'hidden');
    reconnect();
    await waitFor(() => {
      expect(screen.queryByRole('region', { name: 'Закреплённые' })).not.toBeInTheDocument();
    });

    syncServer.change('folder', food.id, {});
    syncServer.change('link', link.id, {});
    reconnect();
    await waitFor(() => {
      expect(folderRows('Закреплённые')).toEqual(['bookmark/indigo+shared · Еда, Общая1']);
    });
  });
});

describe('«Настройки папки»', () => {
  it('opens from «⋯»; its Owner renames the Folder and changes its icon and Visibility', async () => {
    syncServer.seed('folder', [cinema]);
    const user = userEvent.setup();
    const app = renderApp(`/links/folders/${cinema.id}`);
    await screen.findByRole('heading', { level: 1, name: 'Кино' });
    await pickFromMoreMenu(user, 'Настройки');
    await screen.findByRole('heading', { level: 1, name: 'Настройки папки' });
    expect(app.location()).toBe(`/links/folders/${cinema.id}/settings`);

    const name = screen.getByRole('textbox', { name: 'Название' });
    await user.clear(name);
    await user.type(name, 'Фильмы{Enter}');
    await user.click(screen.getByRole('radio', { name: 'Личная' }));
    await user.click(screen.getByRole('button', { name: 'Иконка' }));
    await user.click(await screen.findByRole('radio', { name: 'Книга' }));

    await waitFor(() => {
      expect(syncServer.row('folder', cinema.id)).toMatchObject({
        name: 'Фильмы',
        visibility: 'PRIVATE',
        icon: 'book',
        iconColor: 'red',
      });
    });
  });

  it('lets the other Member rename a Shared Folder and change its icon, no more', async () => {
    syncServer.seed('folder', [food]);
    renderApp(`/links/folders/${food.id}/settings`);

    expect(await screen.findByRole('textbox', { name: 'Название' })).toHaveValue('Еда');
    expect(screen.getByRole('button', { name: 'Иконка' })).toBeInTheDocument();
    expect(screen.queryByRole('radio')).not.toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Удалить папку' })).not.toBeInTheDocument();
  });

  it.each([
    [0, 'Удалить папку „Кино“?'],
    [1, 'Удалить папку „Кино“ и 1 ссылку в ней?'],
    [3, 'Удалить папку „Кино“ и 3 ссылки в ней?'],
    [5, 'Удалить папку „Кино“ и 5 ссылок в ней?'],
  ])('asks before deleting a Folder with %i Links: «%s»', async (count, question) => {
    const links = Array.from({ length: count }, (_, n) =>
      linkRow(n + 1, cinema.id, 'https://example.com'),
    );
    syncServer.seed('folder', [cinema, food]);
    syncServer.seed('link', [linkRow(20, food.id, 'https://example.com/soup'), ...links]);
    const user = userEvent.setup();
    const app = renderApp(`/links/folders/${cinema.id}/settings`);

    await user.click(await screen.findByRole('button', { name: 'Удалить папку' }));
    const asked = await screen.findByRole('dialog', { name: question });
    expect(syncServer.operations('folder')).toEqual([]);
    await user.click(within(asked).getByRole('button', { name: 'Удалить' }));

    expect(app.location()).toBe('/links');
    await waitFor(() => {
      expect(syncServer.rows('folder').map(({ id }) => id)).toEqual([food.id]);
    });
    expect(syncServer.rows('link')).toHaveLength(1);
  });

  it('says so when the Folder goes while it is open', async () => {
    syncServer.seed('folder', [food]);
    renderApp(`/links/folders/${food.id}`);
    await screen.findByRole('heading', { level: 1, name: 'Еда' });

    syncServer.change('folder', food.id, 'hidden');
    reconnect();

    expect(await screen.findByText('Такой папки нет')).toBeInTheDocument();
    expect(backLink()).toHaveAccessibleName('Ссылки');
  });
});

describe('Offline', () => {
  it('makes, pins and renames a Folder, keeps it over a restart, and sends it all later', async () => {
    syncServer.seed('folder', [annasFolder]);
    const user = userEvent.setup();
    const first = renderApp('/links');
    await screen.findByRole('link', { name: /Моё/ });
    syncServer.goOffline();

    await user.click(screen.getByRole('button', { name: 'Новая папка' }));
    await user.type(await screen.findByRole('textbox', { name: 'Название' }), 'Кино');
    await user.click(screen.getByRole('button', { name: 'Готово' }));
    await user.click(await screen.findByRole('link', { name: /Кино/ }));
    await screen.findByRole('heading', { level: 1, name: 'Кино' });
    await pickFromMoreMenu(user, 'Закрепить');
    await openMoreMenu(user);
    await user.click(await screen.findByRole('menuitem', { name: 'Настройки' }));
    await user.type(await screen.findByRole('textbox', { name: 'Название' }), ' дома{Enter}');
    // Its Owner at once: Visibility and deleting are there.
    expect(screen.getByRole('button', { name: 'Удалить папку' })).toBeInTheDocument();
    first.unmount();

    renderApp('/links', { offline: true });
    await waitFor(() => {
      expect(folderRows('Закреплённые')).toEqual(['bookmark/indigo+private · Кино дома, Личная0']);
    });
    expect(syncServer.operations('folder')).toEqual([]);

    reconnect();
    await waitFor(() => {
      expect(syncServer.rows('folder').map(({ name }) => name)).toEqual(['Моё', 'Кино дома']);
      expect(syncServer.rows('folder_pin')).toHaveLength(1);
    });
  });

  it('a store from before «Ссылки» gets the Folders, still sending what was waiting', async () => {
    await upgradeStoreFrom(23, async (older) => {
      await older.table('meta').bulkPut([
        { key: 'version', value: 1 },
        { key: 'tables', value: ['member', 'pin'] },
      ]);
      await older.table('outbox').add({
        table: 'module_choice',
        id: moduleChoiceRow('links', {}).id,
        op: 'upsert',
        fields: { module: 'links', shown: true },
        creates: true,
      });
    });
    syncServer.seed('folder', [cinema]);

    renderApp('/links');

    expect(await screen.findByRole('link', { name: /Кино/ })).toBeInTheDocument();
    await waitFor(() => {
      expect(syncServer.operations('module_choice')).toHaveLength(1);
    });
  });
});
