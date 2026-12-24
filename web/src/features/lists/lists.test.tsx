import { screen, waitFor, within } from '@testing-library/react';
import userEvent, { type UserEvent } from '@testing-library/user-event';
import { beforeEach, describe, expect, it } from 'vitest';
import ru from '@/shared/i18n/locales/ru.json';
import { UUID_V4, anna, boris, itemRow, listRow, pinRow, sessionHandler } from '@/test/fixtures';
import { listIconOf, visibilityBadgeOf } from '@/test/listIcon';
import { navBarButton, pickFromMoreMenu } from '@/test/navBar';
import { pinnedRows, pinnedSection } from '@/test/home';
import { renderApp } from '@/test/renderApp';
import { server } from '@/test/server';
import { reconnect, syncServer } from '@/test/syncServer';

// Lists live in the local store and reach the server through the Outbox (spec #3, tickets #55, #56):
// «Списки» lists them by kind, «Новый …» creates one (offline too), a List opens its own screen, and
// its «Настройки списка» screen (#63), opened from its «⋯» (#214), renames it, changes its
// Visibility and deletes it (both Owner only, #64).

const groceries = listRow(1, 'Супермаркет', 'SHOPPING');

/**
 * Each List row of «Списки» under the chosen kind, top to bottom, as «icon+badge · text»: the
 * icon square's picture and colour and its Visibility badge, the text the name, the Visibility
 * VoiceOver reads, then the count of open Items.
 */
async function listRows() {
  await screen.findByRole('radiogroup', { name: 'Вид' });
  return within(screen.getByRole('main'))
    .queryAllByRole('link')
    .map((row) => `${listIconOf(row)}+${visibilityBadgeOf(row)} · ${row.textContent}`);
}

/** Picks «Настройки» from the List screen's «⋯». */
async function openSettingsFromMenu(user: UserEvent) {
  await pickFromMoreMenu(user, 'Настройки');
}

/** Opens «Супермаркет» from «Закреплённые» on Home, then its «Настройки списка». */
async function openSettingsFromHome(user: UserEvent) {
  await user.click(
    await within(await pinnedSection()).findByRole('link', {
      name: /Супермаркет/,
    }),
  );
  await screen.findByRole('heading', { level: 1, name: 'Супермаркет' });
  await openSettingsFromMenu(user);
}

/** Chooses the kind on «Списки» and opens its «Новый …» sheet from the nav bar's «+». */
async function openSheet(user: UserEvent, kind = ru.lists.kind.shopping, title = NEW.shopping) {
  await user.click(await screen.findByRole('radio', { name: kind }));
  await user.click(navBarButton(title));
  return screen.getByRole('dialog', { name: title });
}

const NEW = ru.lists.newKind;

beforeEach(() => {
  document.cookie = 'XSRF-TOKEN=token-from-server';
  server.use(sessionHandler({ bootstrapRequired: false, member: anna }).handler);
});

describe('«Списки»', () => {
  it('shows each List’s count of open Items, following the Items as they change', async () => {
    const pharmacy = listRow(2, 'Аптека', 'SHOPPING');
    syncServer.seed('list', [groceries, pharmacy]);
    syncServer.seed('item', [
      itemRow(1, groceries.id, 'Молоко'),
      itemRow(2, groceries.id, 'Хлеб'),
      itemRow(3, groceries.id, 'Сыр', { done: true }),
      itemRow(4, pharmacy.id, 'Аспирин'),
    ]);

    renderApp('/lists');
    // The screen first, on a wait of its own: on a busy computer it alone may take most of a second.
    await listRows();

    await waitFor(async () => {
      expect(await listRows()).toEqual([
        'cart/green+shared · Аптека, Общий1',
        'cart/green+shared · Супермаркет, Общий2',
      ]);
    });

    // Boris ticks Хлеб off and adds Йод to the pharmacy List.
    syncServer.change('item', itemRow(2, '', '').id, { done: true, doneById: boris.id });
    syncServer.seed('item', [itemRow(5, pharmacy.id, 'Йод')]);
    window.dispatchEvent(new Event('online'));

    await waitFor(async () => {
      expect(await listRows()).toEqual([
        'cart/green+shared · Аптека, Общий2',
        'cart/green+shared · Супермаркет, Общий1',
      ]);
    });
  });

  it('shows a List the other Member shared once the pull brings it', async () => {
    renderApp('/lists');
    await listRows();

    syncServer.seed('list', [{ ...groceries, ownerId: boris.id }]);
    window.dispatchEvent(new Event('online'));

    expect(await within(screen.getByRole('main')).findByText('Супермаркет')).toBeInTheDocument();
  });
});

describe('The «Новый …» sheet', () => {
  it('creates a Shared List of the chosen kind by default, under an id made on the client', async () => {
    const user = userEvent.setup();

    renderApp('/lists');
    const sheet = await openSheet(user);
    expect(within(sheet).queryByRole('radiogroup', { name: 'Вид' })).not.toBeInTheDocument();
    // The Visibility row shows no label, but screen readers still hear its name.
    const visibility = within(sheet).getByRole('radiogroup', { name: 'Видимость' });
    expect(within(visibility).getByRole('radio', { name: 'Общий' })).toBeChecked();
    await user.type(within(sheet).getByRole('textbox', { name: 'Название' }), '  Аптека ');
    await user.click(within(sheet).getByRole('button', { name: 'Готово' }));

    await waitFor(async () => {
      expect(await listRows()).toEqual(['cart/green+shared · Аптека, Общий0']);
    });
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument();
    await waitFor(() => {
      expect(syncServer.operations('list')).toHaveLength(1);
    });
    const [created] = syncServer.operations('list');
    expect(created?.id).toMatch(UUID_V4);
    expect(created?.op).toBe('upsert');
    expect(created?.fields).toEqual({ name: 'Аптека', kind: 'SHOPPING', visibility: 'SHARED' });
    expect(syncServer.pushes[0]?.csrf).toBe('token-from-server');
  });

  it('opens without focus in «Название», so a phone’s keyboard stays closed', async () => {
    const user = userEvent.setup();

    renderApp('/lists');
    const sheet = await openSheet(user);

    expect(sheet).toHaveFocus();
    expect(within(sheet).getByRole('textbox', { name: 'Название' })).not.toHaveFocus();
  });

  it('pins the new List to Home with «Закрепить на главной», sending the List first', async () => {
    const user = userEvent.setup();

    const app = renderApp('/lists');
    const sheet = await openSheet(user);
    const pin = within(sheet).getByRole('switch', { name: 'Закрепить на главной' });
    expect(pin).not.toBeChecked();
    await user.type(within(sheet).getByRole('textbox', { name: 'Название' }), 'Аптека');
    await user.click(pin);
    await user.click(within(sheet).getByRole('button', { name: 'Готово' }));

    await waitFor(() => {
      expect(syncServer.operations('pin')).toHaveLength(1);
    });
    const [list] = syncServer.operations('list');
    const [created] = syncServer.operations('pin');
    expect(created).toMatchObject({ op: 'upsert', fields: { listId: list?.id } });
    expect(syncServer.pushes.flatMap((push) => push.operations.map(({ table }) => table))).toEqual([
      'list',
      'pin',
    ]);
    await app.router.navigate('/');
    await waitFor(async () => {
      expect(await pinnedRows()).toEqual(['cart/green+shared · Аптека, Общий0']);
    });
  });

  it('creates a List offline at once, and sends it under the same id when the server is back', async () => {
    const user = userEvent.setup();

    renderApp('/lists');
    await listRows();
    syncServer.goOffline();
    const sheet = await openSheet(user, ru.lists.kind.todo, NEW.todo);
    await user.type(within(sheet).getByRole('textbox', { name: 'Название' }), 'Ремонт');
    await user.click(within(sheet).getByRole('radio', { name: 'Личный' }));
    await user.click(within(sheet).getByRole('button', { name: 'Готово' }));

    await waitFor(async () => {
      expect(await listRows()).toEqual(['listChecks/blue+private · Ремонт, Личный0']);
    });
    expect(syncServer.pushes).toEqual([]);

    reconnect();

    await waitFor(() => {
      expect(syncServer.operations('list')).toHaveLength(1);
    });
    const id = syncServer.operations('list')[0]?.id ?? '';
    expect(syncServer.row('list', id)).toEqual({
      id,
      name: 'Ремонт',
      kind: 'TODO',
      visibility: 'PRIVATE',
    });
  });

  it('asks no Visibility for a Wish list: it is always Shared', async () => {
    const user = userEvent.setup();

    renderApp('/lists');
    const sheet = await openSheet(user, ru.lists.kind.wish, NEW.wish);
    expect(within(sheet).queryByRole('radio', { name: 'Личный' })).not.toBeInTheDocument();
    expect(within(sheet).queryByRole('radio', { name: 'Общий' })).not.toBeInTheDocument();
    await user.type(
      within(sheet).getByRole('textbox', { name: 'Название' }),
      'Желания Маши{Enter}',
    );

    await waitFor(() => {
      expect(syncServer.operations('list').map((op) => op.fields)).toEqual([
        { name: 'Желания Маши', kind: 'WISH', visibility: 'SHARED' },
      ]);
    });
  });

  it('asks for a name without saving anything', async () => {
    const user = userEvent.setup();

    renderApp('/lists');
    const sheet = await openSheet(user);
    await user.click(within(sheet).getByRole('button', { name: 'Готово' }));

    expect(within(sheet).getByRole('textbox', { name: 'Название' })).toHaveAccessibleDescription(
      'Заполните это поле',
    );
    expect(screen.getByRole('dialog', { name: NEW.shopping })).toBeInTheDocument();
    expect(syncServer.operations('list')).toEqual([]);
  });

  it('takes a rejected new List off «Списки» and says why it wasn’t saved', async () => {
    syncServer.rejectWhen(() => ({ code: 'list.wish_shared_only' }));
    const user = userEvent.setup();

    renderApp('/lists');
    const sheet = await openSheet(user);
    await user.type(within(sheet).getByRole('textbox', { name: 'Название' }), 'Аптека');
    await user.click(within(sheet).getByRole('button', { name: 'Готово' }));

    expect(
      await screen.findByText('Не удалось сохранить: список желаний всегда общий'),
    ).toBeInTheDocument();
    await waitFor(() => {
      expect(within(screen.getByRole('main')).queryByText('Аптека')).not.toBeInTheDocument();
    });
  });
});

describe('The List screen', () => {
  it.each([
    ['SHOPPING', 'Товаров пока нет'],
    ['TODO', 'Задач пока нет'],
    ['WISH', 'Желаний пока нет'],
  ] as const)('opens from Home: a pinned %s List, still empty, says «%s»', async (kind, empty) => {
    const opened = listRow(9, 'Мой список', kind);
    syncServer.seed('list', [opened]);
    syncServer.seed('pin', [pinRow(1, opened.id)]);
    const user = userEvent.setup();

    const app = renderApp('/');
    await user.click(await screen.findByRole('link', { name: /Мой список/ }));

    expect(app.location()).toBe(`/lists/${opened.id}`);
    expect(
      await screen.findByRole('heading', { level: 1, name: 'Мой список' }),
    ).toBeInTheDocument();
    expect(await screen.findByText(empty)).toBeInTheDocument();
    await user.click(screen.getByRole('link', { name: 'Семья' }));
    expect(app.location()).toBe('/');
  });

  it('says so when the List doesn’t exist (any more)', async () => {
    renderApp(`/lists/${groceries.id}`);

    expect(
      await screen.findByText('Такого списка нет: возможно, его удалили.'),
    ).toBeInTheDocument();
  });
});

describe('The «Настройки списка» screen', () => {
  const settingsPath = `/lists/${groceries.id}/settings`;

  it('opens from «Настройки» in the List screen’s «⋯», which shows only the Items, and goes back to the List', async () => {
    syncServer.seed('list', [groceries]);
    const user = userEvent.setup();

    const app = renderApp(`/lists/${groceries.id}`);
    await screen.findByRole('heading', { level: 1, name: 'Супермаркет' });
    expect(await screen.findByText('Товаров пока нет')).toBeInTheDocument();
    expect(screen.queryByRole('region', { name: 'Настройки списка' })).not.toBeInTheDocument();
    expect(screen.queryByRole('textbox', { name: 'Название' })).not.toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Удалить список' })).not.toBeInTheDocument();

    await openSettingsFromMenu(user);

    expect(app.location()).toBe(settingsPath);
    expect(
      await screen.findByRole('heading', { level: 1, name: 'Настройки списка' }),
    ).toBeInTheDocument();
    expect(screen.getByRole('textbox', { name: 'Название' })).toHaveValue('Супермаркет');
    await user.click(screen.getByRole('link', { name: 'Супермаркет' }));
    expect(app.location()).toBe(`/lists/${groceries.id}`);
  });

  it('renames the List from «Название», whoever owns it, sending only the name', async () => {
    syncServer.seed('list', [{ ...groceries, ownerId: boris.id }]);
    const user = userEvent.setup();

    renderApp(settingsPath);
    const name = await screen.findByRole('textbox', { name: 'Название' });
    expect(name).toHaveValue('Супермаркет');
    await user.clear(name);
    await user.type(name, 'Ашан{Enter}');

    // The back link names the List: renamed at once.
    expect(await screen.findByRole('link', { name: 'Ашан' })).toBeInTheDocument();
    await waitFor(() => {
      expect(syncServer.operations('list')).toEqual([
        { table: 'list', id: groceries.id, op: 'upsert', fields: { name: 'Ашан' } },
      ]);
    });
  });

  it('lets the Owner make a Shared List Private and Shared again', async () => {
    syncServer.seed('list', [groceries]);
    const user = userEvent.setup();

    renderApp(settingsPath);
    const visibility = await screen.findByRole('radiogroup', { name: 'Видимость' });
    expect(within(visibility).getByRole('radio', { name: 'Общий' })).toBeChecked();
    await user.click(within(visibility).getByRole('radio', { name: 'Личный' }));

    await waitFor(() => {
      expect(syncServer.row('list', groceries.id)).toMatchObject({ visibility: 'PRIVATE' });
    });
    await user.click(within(visibility).getByRole('radio', { name: 'Общий' }));
    await waitFor(() => {
      expect(syncServer.operations('list').map((op) => op.fields)).toEqual([
        { visibility: 'PRIVATE' },
        { visibility: 'SHARED' },
      ]);
    });
  });

  it.each([
    ['another Member’s List', { ...groceries, ownerId: boris.id }],
    ['a Wish list', listRow(3, 'Подарки', 'WISH')],
  ])('shows no Visibility for %s', async (_, shown) => {
    syncServer.seed('list', [shown]);

    renderApp(`/lists/${shown.id}/settings`);

    expect(await screen.findByRole('textbox', { name: 'Название' })).toHaveValue(shown.name);
    expect(screen.queryByRole('radiogroup')).not.toBeInTheDocument();
    expect(screen.queryByRole('radio', { name: 'Личный' })).not.toBeInTheDocument();
  });

  it.each([
    ['shows', 'the Owner', groceries.ownerId, true],
    ['hides', 'another Member', boris.id, false],
  ])('%s «Удалить список» for %s', async (_, __, ownerId, shown) => {
    syncServer.seed('list', [{ ...groceries, ownerId }]);

    renderApp(settingsPath);

    expect(await screen.findByRole('textbox', { name: 'Название' })).toHaveValue('Супермаркет');
    expect(screen.queryByRole('button', { name: 'Удалить список' }) !== null).toBe(shown);
  });

  it('counts a List created here as the Member’s own before the pull brings its Owner', async () => {
    const user = userEvent.setup();

    renderApp('/lists');
    await listRows();
    syncServer.goOffline();
    const sheet = await openSheet(user, ru.lists.kind.todo, NEW.todo);
    await user.type(within(sheet).getByRole('textbox', { name: 'Название' }), 'Ремонт');
    await user.click(within(sheet).getByRole('button', { name: 'Готово' }));
    // Until the sheet has closed, the screen under it (`main`) is hidden from the accessibility tree.
    await waitFor(() => {
      expect(screen.queryByRole('dialog')).not.toBeInTheDocument();
    });
    await user.click(await within(screen.getByRole('main')).findByRole('link', { name: /Ремонт/ }));
    await screen.findByRole('heading', { level: 1, name: 'Ремонт' });
    await openSettingsFromMenu(user);

    expect(await screen.findByRole('button', { name: 'Удалить список' })).toBeInTheDocument();
    expect(screen.getByRole('radiogroup', { name: 'Видимость' })).toBeInTheDocument();
  });

  it('says only the Owner may do it when the server rejects deleting the List', async () => {
    syncServer.seed('list', [groceries]);
    syncServer.seed('pin', [pinRow(1, groceries.id)]);
    syncServer.rejectWhen((op) => op.op === 'delete' && { code: 'list.owner_only' });
    const user = userEvent.setup();

    renderApp('/');
    await openSettingsFromHome(user);
    await user.click(await screen.findByRole('button', { name: 'Удалить список' }));
    await user.click(within(screen.getByRole('dialog')).getByRole('button', { name: 'Удалить' }));

    expect(
      await screen.findByText('Не удалось сохранить: это может сделать только владелец списка'),
    ).toBeInTheDocument();
    await waitFor(async () => {
      expect(await pinnedRows()).toEqual(['cart/green+shared · Супермаркет, Общий0']);
    });
  });

  it('deletes the List after the action sheet and goes back to Home, where it was opened', async () => {
    const pharmacy = listRow(2, 'Аптека', 'SHOPPING');
    syncServer.seed('list', [groceries, pharmacy]);
    syncServer.seed('pin', [pinRow(1, groceries.id), pinRow(2, pharmacy.id)]);
    const user = userEvent.setup();

    const app = renderApp('/');
    await openSettingsFromHome(user);
    await user.click(await screen.findByRole('button', { name: 'Удалить список' }));
    const sheet = screen.getByRole('dialog', {
      name: 'Удалить „Супермаркет“ со всем содержимым?',
    });
    expect(syncServer.operations('list')).toEqual([]);
    await user.click(within(sheet).getByRole('button', { name: 'Удалить' }));

    await waitFor(() => {
      expect(app.location()).toBe('/');
    });
    await waitFor(async () => {
      expect(await pinnedRows()).toEqual(['cart/green+shared · Аптека, Общий0']);
    });
    await waitFor(() => {
      expect(syncServer.operations('list')).toEqual([
        { table: 'list', id: groceries.id, op: 'delete' },
      ]);
    });
  });

  it('doesn’t bring back a List deleted on the server with a change made during a full pull', async () => {
    const pharmacy = listRow(2, 'Аптека', 'SHOPPING');
    syncServer.seed('list', [{ ...groceries, ownerId: boris.id }, pharmacy]);
    syncServer.seed('pin', [pinRow(1, pharmacy.id)]);
    const user = userEvent.setup();

    const app = renderApp(`/lists/${groceries.id}`);
    await screen.findByRole('heading', { level: 1, name: 'Супермаркет' });
    // Boris deletes it; this device hasn't pulled since.
    syncServer.change('list', groceries.id, 'deleted');
    // A rejected Item makes the next pull a full one, which leaves deleted Lists out; it waits.
    syncServer.rejectWhen((op) => op.table === 'item');
    const release = syncServer.holdPulls();
    const pullsBefore = syncServer.pulls.length;
    await user.type(await screen.findByRole('textbox', { name: 'Новый товар' }), 'Хлеб{Enter}');
    await waitFor(() => {
      expect(syncServer.pulls.slice(pullsBefore)).toContain(0);
    });
    // Renamed while that pull is under way: the rename is still in the Outbox when it lands.
    await openSettingsFromMenu(user);
    const name = await screen.findByRole('textbox', { name: 'Название' });
    await user.clear(name);
    await user.type(name, 'Ашан{Enter}');
    release();

    expect(
      await screen.findByText('Такого списка нет: возможно, его удалили.'),
    ).toBeInTheDocument();
    await waitFor(() => {
      expect(syncServer.operations('list')).toHaveLength(1);
    });
    await user.click(screen.getByRole('link', { name: 'Семья' }));
    expect(app.location()).toBe('/');
    await waitFor(async () => {
      expect(await pinnedRows()).toEqual(['cart/green+shared · Аптека, Общий0']);
    });
  });

  it.each([
    ['the List screen', `/lists/${groceries.id}`, 'Новый товар'],
    ['«Настройки списка»', settingsPath, 'Название'],
  ])(
    'says the List is gone when it disappears while %s is open, with the way back to Home',
    async (_, path, field) => {
      syncServer.seed('list', [{ ...groceries, ownerId: boris.id }]);
      const user = userEvent.setup();

      const app = renderApp(path);
      await screen.findByRole('textbox', { name: field });

      // Deleted, or made Private by Boris: either way the pull brings a tombstone.
      syncServer.change('list', groceries.id, 'deleted');
      window.dispatchEvent(new Event('online'));

      expect(await screen.findByRole('alert')).toHaveTextContent(
        'Такого списка нет: возможно, его удалили.',
      );
      expect(screen.queryByRole('textbox', { name: field })).not.toBeInTheDocument();
      expect(screen.queryByRole('button', { name: 'Удалить список' })).not.toBeInTheDocument();
      await user.click(screen.getByRole('link', { name: 'Семья' }));
      expect(app.location()).toBe('/');
    },
  );
});
