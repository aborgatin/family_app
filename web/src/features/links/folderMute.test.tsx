import { screen, waitFor } from '@testing-library/react';
import userEvent, { type UserEvent } from '@testing-library/user-event';
import { beforeEach, describe, expect, it } from 'vitest';
import { anna, boris, sessionHandler } from '@/test/fixtures';
import { annasFolder, folderMuteRow, folderRow } from '@/test/links';
import { openMoreMenu, pickFromMoreMenu } from '@/test/navBar';
import { upgradeStoreFrom } from '@/test/olderStore';
import { renderApp } from '@/test/renderApp';
import { server } from '@/test/server';
import { reconnect, syncServer } from '@/test/syncServer';

// Mute of a Folder (spec #235, ticket #264): «Без уведомлений» in a Shared Folder's «⋯» stops
// Notifications about Links added there for this Member. A synced row of its own, written through
// the Outbox, so it works offline. Anna is the Member on this device.

const cinema = folderRow(1, 'Кино');
const food = folderRow(2, 'Еда', { ownerId: boris.id });

const MUTE = 'Без уведомлений';
const UNMUTE = 'Включить уведомления';

beforeEach(() => {
  document.cookie = 'XSRF-TOKEN=token-from-server';
  server.use(sessionHandler({ bootstrapRequired: false, member: anna }).handler);
});

async function openFolder(folder: { id: string; name: string }, options?: { offline: boolean }) {
  const app = renderApp(`/links/folders/${folder.id}`, options);
  await screen.findByRole('heading', { level: 1, name: folder.name });
  return app;
}

/** Waits until the open Folder's «⋯» offers `entry`, then closes the menu. */
async function menuOffers(user: UserEvent, entry: string) {
  await openMoreMenu(user);
  expect(await screen.findByRole('menuitem', { name: entry })).toBeInTheDocument();
  await user.keyboard('{Escape}');
}

describe('«Без уведомлений» in a Folder’s «⋯»', () => {
  it('Mutes a Shared Folder, whoever owns it, and is then «Включить уведомления»', async () => {
    syncServer.seed('folder', [food]);
    const user = userEvent.setup();
    await openFolder(food);

    await pickFromMoreMenu(user, MUTE);

    await waitFor(() => {
      expect(syncServer.operations('folder_mute')).toMatchObject([
        { op: 'upsert', fields: { folderId: food.id } },
      ]);
    });
    await menuOffers(user, UNMUTE);
    expect(screen.queryByRole('menuitem', { name: MUTE })).not.toBeInTheDocument();
  });

  it('is undone, deleting every Mute of the Folder (two devices may have Muted it)', async () => {
    syncServer.seed('folder', [cinema, food]);
    syncServer.seed('folder_mute', [
      folderMuteRow(1, cinema.id),
      folderMuteRow(2, cinema.id),
      folderMuteRow(3, food.id),
    ]);
    const user = userEvent.setup();
    await openFolder(cinema);

    await pickFromMoreMenu(user, UNMUTE);

    await waitFor(() => {
      expect(syncServer.rows('folder_mute')).toEqual([folderMuteRow(3, food.id)]);
    });
    await menuOffers(user, MUTE);
  });

  it('is not there on a Private Folder', async () => {
    syncServer.seed('folder', [annasFolder]);
    const user = userEvent.setup();
    await openFolder(annasFolder);

    await openMoreMenu(user);

    expect((await screen.findAllByRole('menuitem')).map(({ textContent }) => textContent)).toEqual([
      'Закрепить',
      'Настройки',
    ]);
  });

  it('works offline, also after a restart with no connection, and is sent later', async () => {
    syncServer.seed('folder', [cinema]);
    const user = userEvent.setup();
    const first = await openFolder(cinema);
    syncServer.goOffline();
    await pickFromMoreMenu(user, MUTE);
    await menuOffers(user, UNMUTE);
    first.unmount();

    await openFolder(cinema, { offline: true });
    await menuOffers(user, UNMUTE);
    expect(syncServer.operations('folder_mute')).toEqual([]);

    reconnect();
    await waitFor(() => {
      expect(syncServer.rows('folder_mute')).toMatchObject([{ folderId: cinema.id }]);
    });
    await menuOffers(user, UNMUTE);
  });

  it('says why when its Owner made the Folder Private meanwhile', async () => {
    syncServer.seed('folder', [cinema]);
    syncServer.rejectWhen(
      (op) => op.table === 'folder_mute' && { code: 'folder_mute.private_folder' },
    );
    const user = userEvent.setup();
    await openFolder(cinema);

    await pickFromMoreMenu(user, MUTE);

    expect(
      await screen.findByText('Не удалось сохранить: в личной папке уведомлений нет'),
    ).toBeInTheDocument();
    await menuOffers(user, MUTE);
  });

  it('goes with a Folder that leaves the phone: Shared again, it is not Muted', async () => {
    syncServer.seed('folder', [food]);
    syncServer.seed('folder_mute', [folderMuteRow(1, food.id)]);
    const user = userEvent.setup();
    await openFolder(food);
    await menuOffers(user, UNMUTE);

    syncServer.change('folder', food.id, 'deleted');
    reconnect();
    await screen.findByText('Такой папки нет');
    syncServer.change('folder', food.id, {});
    reconnect();

    await screen.findByRole('heading', { level: 1, name: 'Еда' });
    await menuOffers(user, MUTE);
  });
});

describe('A store from before Mutes of Folders', () => {
  it('gets them with the next pull, still sending what was waiting', async () => {
    await upgradeStoreFrom(24, async (older) => {
      await older.table('meta').bulkPut([
        { key: 'version', value: 1 },
        { key: 'tables', value: ['member', 'folder', 'link', 'folder_pin', 'last_folder'] },
      ]);
      await older.table('folder').put({ ...cinema, name: 'Кино дома' });
      await older
        .table('outbox')
        .add({ table: 'folder', id: cinema.id, op: 'upsert', fields: { name: 'Кино дома' } });
    });
    syncServer.seed('folder', [cinema]);
    syncServer.seed('folder_mute', [folderMuteRow(1, cinema.id)]);
    const user = userEvent.setup();

    await openFolder({ ...cinema, name: 'Кино дома' });

    await waitFor(() => {
      expect(syncServer.row('folder', cinema.id)).toMatchObject({ name: 'Кино дома' });
    });
    await pickFromMoreMenu(user, UNMUTE);
    await waitFor(() => {
      expect(syncServer.rows('folder_mute')).toEqual([]);
    });
  });
});
