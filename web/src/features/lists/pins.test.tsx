import { screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { beforeEach, describe, expect, it } from 'vitest';
import {
  UUID_V4,
  anna,
  boris,
  childListRow,
  itemRow,
  listRow,
  masha,
  pinRow,
  sessionHandler,
} from '@/test/fixtures';
import { goalListRow, goalRow, goalsProfileRow } from '@/test/goals';
import { backLink, openMoreMenu, pickFromMoreMenu } from '@/test/navBar';
import { upgradeStoreFrom } from '@/test/olderStore';
import { pinnedLinks, pinnedRows, pinnedSection } from '@/test/home';
import { renderApp } from '@/test/renderApp';
import { server } from '@/test/server';
import { reconnect, syncServer } from '@/test/syncServer';

// Pins (spec #13 "Pin", ticket #214): a Member pins a List to Home from the List screen's «⋯» and
// unpins it there; Home shows «Закреплённые», only this Member's pinned Lists. A Pin is a synced row
// of its own, written through the Outbox, so it works offline. Anna is the Member on this device.

const groceries = listRow(1, 'Супермаркет', 'SHOPPING');
const pharmacy = listRow(2, 'Аптека', 'SHOPPING', { icon: 'pill', iconColor: 'pink' });
const chores = listRow(3, 'Дом', 'TODO');
const gifts = listRow(4, 'Подарки', 'WISH');
const own = listRow(5, 'Моё', 'TODO', { visibility: 'PRIVATE' });

beforeEach(() => {
  document.cookie = 'XSRF-TOKEN=token-from-server';
  server.use(sessionHandler({ bootstrapRequired: false, member: anna }).handler);
});

describe('«Закреплённые» on Home', () => {
  it('shows the pinned Lists by kind, Покупки, TODO, Желания, then by name, with icons and open Items', async () => {
    syncServer.seed('list', [gifts, chores, own, groceries, pharmacy, listRow(6, 'Дача', 'TODO')]);
    syncServer.seed('pin', [
      pinRow(1, gifts.id),
      pinRow(2, chores.id),
      pinRow(3, own.id),
      pinRow(4, groceries.id),
      pinRow(5, pharmacy.id),
    ]);
    syncServer.seed('item', [
      itemRow(1, groceries.id, 'Молоко'),
      itemRow(2, groceries.id, 'Хлеб'),
      itemRow(3, groceries.id, 'Сыр', { done: true }),
      itemRow(4, own.id, 'Позвонить'),
    ]);

    renderApp('/');

    await waitFor(async () => {
      expect(await pinnedRows()).toEqual([
        'pill/pink+shared · Аптека, Общий0',
        'cart/green+shared · Супермаркет, Общий2',
        'listChecks/blue+shared · Дом, Общий0',
        'listChecks/blue+private · Моё, Личный1',
        'gift/pink+shared · Подарки, Общий0',
      ]);
    });
  });

  it('comes after «Дети», and Home no longer lists every List nor offers to add one', async () => {
    syncServer.seed('child', [masha]);
    syncServer.seed('list', [groceries, chores]);
    syncServer.seed('pin', [pinRow(1, groceries.id)]);

    renderApp('/');

    await within(await pinnedSection()).findByRole('link', { name: /Супермаркет/ });
    const headers = screen.getAllByRole('heading', { level: 2 }).map((h) => h.textContent);
    expect(headers.indexOf('Дети')).toBeLessThan(headers.indexOf('Закреплённые'));
    expect(headers).not.toContain('Покупки');
    expect(screen.queryByRole('link', { name: /Дом/ })).not.toBeInTheDocument();
    expect(
      screen.queryByRole('button', { name: 'Добавить список покупок' }),
    ).not.toBeInTheDocument();
  });

  it('says how to pin a List when none is pinned', async () => {
    syncServer.seed('list', [groceries]);

    renderApp('/');

    expect(
      await within(await pinnedSection()).findByText(
        'Закрепите список через «⋯», чтобы он был здесь',
      ),
    ).toBeInTheDocument();
    expect(await pinnedLinks()).toEqual([]);
  });

  it('hides a Pin of a List the other Member made Private, and shows it again once Shared', async () => {
    const borisList = listRow(7, 'Гараж', 'TODO', { ownerId: boris.id });
    syncServer.seed('list', [groceries, borisList]);
    syncServer.seed('pin', [pinRow(1, groceries.id), pinRow(2, borisList.id)]);

    renderApp('/');
    await waitFor(async () => {
      expect(await pinnedRows()).toEqual([
        'cart/green+shared · Супермаркет, Общий0',
        'listChecks/blue+shared · Гараж, Общий0',
      ]);
    });

    syncServer.change('list', borisList.id, 'hidden');
    reconnect();
    await waitFor(async () => {
      expect(await pinnedRows()).toEqual(['cart/green+shared · Супермаркет, Общий0']);
    });

    syncServer.change('list', borisList.id, { visibility: 'SHARED' });
    reconnect();
    await waitFor(async () => {
      expect(await pinnedRows()).toEqual([
        'cart/green+shared · Супермаркет, Общий0',
        'listChecks/blue+shared · Гараж, Общий0',
      ]);
    });
  });

  it('shows a pinned Goal list by its Goal’s name while the Goals switch is on, and opens its Goal page', async () => {
    const marathon = goalRow(1, 'Марафон', 2026);
    const steps = goalListRow(1, marathon);
    syncServer.seed('goals_profile', [goalsProfileRow(true)]);
    syncServer.seed('goal', [marathon]);
    syncServer.seed('list', [steps]);
    syncServer.seed('pin', [pinRow(1, steps.id)]);
    syncServer.seed('item', [itemRow(1, steps.id, 'Записаться на забег')]);
    const user = userEvent.setup();

    const app = renderApp('/');
    await waitFor(async () => {
      expect(await pinnedRows()).toEqual(['listChecks/blue+private · Марафон, Личный1']);
    });
    await user.click(within(await pinnedSection()).getByRole('link', { name: /Марафон/ }));

    await screen.findByRole('heading', { level: 1, name: 'Марафон' });
    expect(app.location()).toBe(`/goals/${marathon.id}`);
  });

  it('hides a pinned Goal list while the Goals switch is off', async () => {
    const marathon = goalRow(1, 'Марафон', 2026);
    const steps = goalListRow(1, marathon);
    syncServer.seed('goals_profile', [goalsProfileRow(false)]);
    syncServer.seed('goal', [marathon]);
    syncServer.seed('list', [groceries, steps]);
    syncServer.seed('pin', [pinRow(1, steps.id), pinRow(2, groceries.id)]);

    renderApp('/');

    await waitFor(async () => {
      expect(await pinnedRows()).toEqual(['cart/green+shared · Супермаркет, Общий0']);
    });
  });
});

describe('The icons of «Закреплённые»', () => {
  it('create a List with «Закрепить на главной» on, which then shows there', async () => {
    const user = userEvent.setup();
    renderApp('/');

    await user.click(within(await pinnedSection()).getByRole('button', { name: 'Новый список' }));
    const sheet = await screen.findByRole('dialog', { name: 'Новый список' });
    expect(within(sheet).getByRole('switch', { name: 'Закрепить на главной' })).toBeChecked();
    await user.type(within(sheet).getByRole('textbox', { name: 'Название' }), 'Дача');
    await user.click(within(sheet).getByRole('radio', { name: 'Покупки' }));
    await user.click(within(sheet).getByRole('button', { name: 'Готово' }));

    await waitFor(async () => {
      expect(await pinnedRows()).toEqual(['cart/green+shared · Дача, Общий0']);
    });
  });

  it('open every List, going back to Home', async () => {
    const user = userEvent.setup();
    const app = renderApp('/');

    await user.click(within(await pinnedSection()).getByRole('link', { name: 'Все списки' }));

    expect(app.location()).toBe('/lists');
    await screen.findByRole('heading', { level: 1, name: 'Списки' });
    expect(backLink()).toHaveAccessibleName('Семья');
  });
});

describe('Back from a List opened from «Закреплённые»', () => {
  it.each([
    ['a List', groceries],
    ['a Child list', childListRow(6, 'Школа', 'TODO')],
  ])('goes to «Семья» from %s', async (_, opened) => {
    syncServer.seed('child', [masha]);
    syncServer.seed('list', [opened]);
    syncServer.seed('pin', [pinRow(1, opened.id)]);
    const user = userEvent.setup();

    const app = renderApp('/');
    await user.click(
      await within(await pinnedSection()).findByRole('link', { name: new RegExp(opened.name) }),
    );
    await screen.findByRole('heading', { level: 1, name: opened.name });

    expect(backLink()).toHaveAccessibleName('Семья');
    await user.click(backLink());
    expect(app.location()).toBe('/');
  });

  describe('a Goal page', () => {
    const marathon = goalRow(1, 'Марафон', 2026);
    const steps = goalListRow(1, marathon);

    beforeEach(() => {
      syncServer.seed('goals_profile', [goalsProfileRow(true)]);
      syncServer.seed('goal', [marathon]);
      syncServer.seed('list', [steps]);
      syncServer.seed('pin', [pinRow(1, steps.id)]);
    });

    it('goes to «Семья» from a Goal page opened from a pinned Goal list', async () => {
      const user = userEvent.setup();
      const app = renderApp('/');
      await user.click(await within(await pinnedSection()).findByRole('link', { name: /Марафон/ }));
      await screen.findByRole('heading', { level: 1, name: 'Марафон' });

      expect(backLink()).toHaveAccessibleName('Семья');
      await user.click(backLink());
      expect(app.location()).toBe('/');
    });

    it('keeps going to the Goals hub from a Goal page opened another way', async () => {
      const user = userEvent.setup();
      const app = renderApp(`/goals/${marathon.id}`);
      await screen.findByRole('heading', { level: 1, name: 'Марафон' });

      expect(backLink()).toHaveAccessibleName('Цели и сферы');
      await user.click(backLink());
      expect(app.location()).toBe('/goals');
    });
  });
});

describe('«⋯» on the List screen', () => {
  it('pins the List under an id made on the client, and it shows on Home', async () => {
    syncServer.seed('list', [chores]);
    const user = userEvent.setup();

    const app = renderApp(`/lists/${chores.id}`);
    await screen.findByRole('heading', { level: 1, name: 'Дом' });
    await pickFromMoreMenu(user, 'Закрепить на главной');

    await waitFor(() => {
      expect(syncServer.operations('pin')).toHaveLength(1);
    });
    const [created] = syncServer.operations('pin');
    expect(created).toMatchObject({ table: 'pin', op: 'upsert', fields: { listId: chores.id } });
    expect(created?.id).toMatch(UUID_V4);
    await openMoreMenu(user);
    expect(
      await screen.findByRole('menuitem', { name: 'Открепить от главной' }),
    ).toBeInTheDocument();
    await user.keyboard('{Escape}');

    expect(backLink()).toHaveAccessibleName('Списки');
    await user.click(backLink());
    await user.click(await screen.findByRole('link', { name: 'Семья' }));
    expect(app.location()).toBe('/');
    await waitFor(async () => {
      expect(await pinnedRows()).toEqual(['listChecks/blue+shared · Дом, Общий0']);
    });
  });

  it('unpins the List, deleting every Pin of it (two devices may have pinned it)', async () => {
    syncServer.seed('list', [chores, groceries]);
    syncServer.seed('pin', [pinRow(1, chores.id), pinRow(2, chores.id), pinRow(3, groceries.id)]);
    const user = userEvent.setup();

    renderApp(`/lists/${chores.id}`);
    await screen.findByRole('heading', { level: 1, name: 'Дом' });
    await pickFromMoreMenu(user, 'Открепить от главной');

    await waitFor(() => {
      expect(syncServer.operations('pin')).toEqual([
        { table: 'pin', id: pinRow(1, chores.id).id, op: 'delete' },
        { table: 'pin', id: pinRow(2, chores.id).id, op: 'delete' },
      ]);
    });
    await openMoreMenu(user);
    expect(
      await screen.findByRole('menuitem', { name: 'Закрепить на главной' }),
    ).toBeInTheDocument();
  });

  it('pins offline at once and sends it when the server is back', async () => {
    syncServer.seed('list', [chores]);
    const user = userEvent.setup();

    renderApp(`/lists/${chores.id}`);
    await screen.findByRole('heading', { level: 1, name: 'Дом' });
    syncServer.goOffline();
    await pickFromMoreMenu(user, 'Закрепить на главной');

    await openMoreMenu(user);
    expect(
      await screen.findByRole('menuitem', { name: 'Открепить от главной' }),
    ).toBeInTheDocument();
    expect(syncServer.operations('pin')).toEqual([]);
    await user.keyboard('{Escape}');

    syncServer.goOnline();
    reconnect();
    await waitFor(() => {
      expect(syncServer.operations('pin')).toHaveLength(1);
    });
  });

  it('opens «Настройки списка» from «Настройки», on a List and on a Child list', async () => {
    const school = childListRow(6, 'Школа', 'TODO');
    syncServer.seed('child', [masha]);
    syncServer.seed('list', [chores, school]);
    const user = userEvent.setup();

    const app = renderApp(`/lists/${school.id}`);
    await screen.findByRole('heading', { level: 1, name: 'Школа' });
    await pickFromMoreMenu(user, 'Настройки');

    await screen.findByRole('heading', { level: 1, name: 'Настройки списка' });
    expect(app.location()).toBe(`/lists/${school.id}/settings`);
  });

  it('pins a Child list too', async () => {
    const school = childListRow(6, 'Школа', 'TODO');
    syncServer.seed('child', [masha]);
    syncServer.seed('list', [school]);
    const user = userEvent.setup();

    renderApp(`/lists/${school.id}`);
    await screen.findByRole('heading', { level: 1, name: 'Школа' });
    await pickFromMoreMenu(user, 'Закрепить на главной');

    await waitFor(() => {
      expect(syncServer.operations('pin')).toMatchObject([
        { table: 'pin', op: 'upsert', fields: { listId: school.id } },
      ]);
    });
  });
});

describe('«⋯» on a Goal page', () => {
  it('pins the Goal’s Goal list and unpins it again', async () => {
    const marathon = goalRow(1, 'Марафон', 2026);
    const steps = goalListRow(1, marathon);
    syncServer.seed('goals_profile', [goalsProfileRow(true)]);
    syncServer.seed('goal', [marathon]);
    syncServer.seed('list', [steps]);
    const user = userEvent.setup();

    renderApp(`/goals/${marathon.id}`);
    await screen.findByRole('heading', { level: 1, name: 'Марафон' });
    await pickFromMoreMenu(user, 'Закрепить на главной');

    await waitFor(() => {
      expect(syncServer.operations('pin')).toMatchObject([
        { table: 'pin', op: 'upsert', fields: { listId: steps.id } },
      ]);
    });
    await pickFromMoreMenu(user, 'Открепить от главной');
    await waitFor(() => {
      expect(syncServer.operations('pin')).toHaveLength(2);
    });
    expect(syncServer.operations('pin')[1]).toMatchObject({ table: 'pin', op: 'delete' });
  });
});

describe('The local store', () => {
  it('upgrades from before Pins, still sending what was waiting', async () => {
    await upgradeStoreFrom(18, async (older) => {
      await older.table('outbox').add({
        table: 'list',
        id: chores.id,
        op: 'upsert',
        fields: { name: 'Дом и сад' },
      });
    });
    syncServer.seed('list', [chores]);
    syncServer.seed('pin', [pinRow(1, chores.id)]);

    renderApp('/');

    await waitFor(async () => {
      expect(await pinnedRows()).toEqual(['listChecks/blue+shared · Дом и сад, Общий0']);
    });
    await waitFor(() => {
      expect(syncServer.operations('list')).toHaveLength(1);
    });
  });
});
