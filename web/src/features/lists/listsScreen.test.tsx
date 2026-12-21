import { screen, waitFor, within } from '@testing-library/react';
import userEvent, { type UserEvent } from '@testing-library/user-event';
import { beforeEach, describe, expect, it } from 'vitest';
import {
  anna,
  boris,
  childListRow,
  invitesHandler,
  itemRow,
  listRow,
  masha,
  membersHandler,
  pinRow,
  sessionHandler,
} from '@/test/fixtures';
import ru from '@/shared/i18n/locales/ru.json';
import { goalListRow, goalRow } from '@/test/goals';
import { listIconOf, visibilityBadgeOf } from '@/test/listIcon';
import { backLink, pickFromMoreMenu } from '@/test/navBar';
import { renderApp } from '@/test/renderApp';
import { server } from '@/test/server';
import { syncServer } from '@/test/syncServer';

// The tab bar «Главная» / «Списки» and the «Списки» screen (spec #13 / #208, ticket #213).

/** The todo List kind's segment and its new List sheet, as the kind texts name them. */
const TODO = ru.lists.kind.todo;
const NEW_TODO_LIST = ru.lists.newKind.todo;

beforeEach(() => {
  document.cookie = 'XSRF-TOKEN=token-from-server';
  server.use(sessionHandler({ bootstrapRequired: false, member: anna }).handler);
});

/** The tab bar, or null where it isn't shown. */
function tabBar() {
  return screen.queryByRole('navigation', { name: 'Вкладки' });
}

/** The tab bar, which must be shown. */
function shownTabBar() {
  const bar = tabBar();
  if (bar === null) throw new Error('no tab bar');
  return bar;
}

/** Each tab as «label» with «*» after the current one. */
function tabs() {
  const bar = tabBar();
  if (bar === null) return null;
  return within(bar)
    .getAllByRole('link')
    .map((tab) => `${tab.textContent}${tab.getAttribute('aria-current') === 'page' ? '*' : ''}`);
}

describe('The tab bar', () => {
  it('shows on Home with «Главная» current, and «Списки» opens the «Списки» screen', async () => {
    const user = userEvent.setup();
    const app = renderApp('/');
    await screen.findByRole('heading', { level: 1, name: 'Семья' });

    expect(tabs()).toEqual(['Главная*', 'Списки']);

    await user.click(within(shownTabBar()).getByRole('link', { name: 'Списки' }));
    expect(app.location()).toBe('/lists');
    expect(await screen.findByRole('heading', { level: 1, name: 'Списки' })).toBeInTheDocument();
    expect(tabs()).toEqual(['Главная', 'Списки*']);

    await user.click(within(shownTabBar()).getByRole('link', { name: 'Главная' }));
    expect(app.location()).toBe('/');
  });

  it.each([
    ['a List', `/lists/${listRow(1, 'Супермаркет', 'SHOPPING').id}`, 'Супермаркет'],
    ['a Child page', `/children/${masha.id}`, 'Маша'],
    ['Settings', '/settings', 'Настройки'],
  ])('doesn’t show on %s', async (_, path, title) => {
    syncServer.seed('list', [listRow(1, 'Супермаркет', 'SHOPPING')]);
    syncServer.seed('child', [masha]);
    server.use(membersHandler([anna, boris]), invitesHandler([]));

    renderApp(path);
    await screen.findByRole('heading', { level: 1, name: title });

    expect(tabBar()).toBeNull();
  });
});

/**
 * What «Списки» shows under its segments, top to bottom: each List row as «icon+badge · text» (name, the
 * Visibility VoiceOver reads, open count), with «[header]» before a row in a group with a header, or the empty text.
 */
function shown() {
  const main = screen.getByRole('main');
  const empty = within(main).queryByText('Списков пока нет');
  if (empty !== null) return ['Списков пока нет'];
  return within(main)
    .queryAllByRole('link')
    .map((row) => {
      const header = row.closest('section')?.querySelector('h2')?.textContent;
      return `${header === undefined ? '' : `[${header}] `}${listIconOf(row)}+${visibilityBadgeOf(row)} · ${row.textContent}`;
    });
}

async function listsScreen() {
  const app = renderApp('/lists');
  await screen.findByRole('radiogroup', { name: 'Вид' });
  return app;
}

describe('«Списки»', () => {
  const groceries = listRow(1, 'Супермаркет', 'SHOPPING');
  const pharmacy = listRow(2, 'Аптека', 'SHOPPING', { icon: 'pill', iconColor: 'pink' });
  const secret = listRow(3, 'Сюрприз', 'SHOPPING', { visibility: 'PRIVATE' });
  const books = listRow(4, 'Бытовое', 'SHOPPING', { visibility: 'PRIVATE' });
  const chores = listRow(5, 'Дом', 'TODO');
  const mashas = childListRow(6, 'Школа', 'TODO');
  const gifts = listRow(7, 'Подарки', 'WISH');
  const marathon = goalRow(1, 'Марафон', 2026);

  beforeEach(() => {
    syncServer.seed('child', [masha]);
    syncServer.seed('goal', [marathon]);
    syncServer.seed('list', [
      groceries,
      pharmacy,
      secret,
      books,
      chores,
      mashas,
      gifts,
      goalListRow(1, marathon),
    ]);
    syncServer.seed('item', [
      itemRow(1, groceries.id, 'Молоко'),
      itemRow(2, groceries.id, 'Хлеб'),
      itemRow(3, groceries.id, 'Сыр', { done: true }),
      itemRow(4, secret.id, 'Торт'),
    ]);
  });

  it('shows «Покупки» first: Shared and Private lists together by name, each with its List icon (#212), its Visibility badge and open Items', async () => {
    await listsScreen();

    expect(screen.getByRole('radio', { name: 'Покупки' })).toBeChecked();
    expect(
      within(screen.getByRole('radiogroup', { name: 'Вид' }))
        .getAllByRole('radio')
        .map((segment) => segment.closest('label')?.textContent),
    ).toEqual(['Покупки', TODO, 'Желания']);
    await waitFor(() => {
      expect(shown()).toEqual([
        'pill/pink+shared · Аптека, Общий0',
        'cart/green+private · Бытовое, Личный0',
        'cart/green+shared · Супермаркет, Общий2',
        'cart/green+private · Сюрприз, Личный1',
      ]);
    });
  });

  it('names each row with its Visibility for VoiceOver', async () => {
    await listsScreen();

    // jsdom joins the open count without a space; a browser reads it after a pause.
    expect(await screen.findByRole('link', { name: /^Сюрприз, Личный/ })).toBeInTheDocument();
    expect(screen.getByRole('link', { name: /^Супермаркет, Общий/ })).toBeInTheDocument();
  });

  it('shows the chosen kind’s Lists, without Child lists or Goal lists', async () => {
    const user = userEvent.setup();
    await listsScreen();
    await waitFor(() => {
      expect(shown()).toHaveLength(4);
    });

    await user.click(screen.getByRole('radio', { name: TODO }));
    expect(shown()).toEqual(['listChecks/blue+shared · Дом, Общий0']);

    await user.click(screen.getByRole('radio', { name: 'Желания' }));
    expect(shown()).toEqual(['gift/pink+shared · Подарки, Общий0']);
  });

  it('says «Списков пока нет» for a kind with no Lists', async () => {
    syncServer.change('list', gifts.id, 'deleted');
    const user = userEvent.setup();
    await listsScreen();

    await user.click(screen.getByRole('radio', { name: 'Желания' }));
    await waitFor(() => {
      expect(shown()).toEqual(['Списков пока нет']);
    });
  });

  it('keeps the chosen kind on this device: it is still chosen after a reload', async () => {
    const user = userEvent.setup();
    const first = await listsScreen();
    await user.click(screen.getByRole('radio', { name: 'Желания' }));
    first.unmount();

    await listsScreen();
    expect(screen.getByRole('radio', { name: 'Желания' })).toBeChecked();
    await waitFor(() => {
      expect(shown()).toEqual(['gift/pink+shared · Подарки, Общий0']);
    });
  });

  it('«+» opens the new List sheet for the chosen kind, and the new List shows under it', async () => {
    const user = userEvent.setup();
    await listsScreen();
    await user.click(screen.getByRole('radio', { name: TODO }));

    await user.click(
      within(screen.getByRole('banner')).getByRole('button', { name: NEW_TODO_LIST }),
    );
    const sheet = screen.getByRole('dialog', { name: NEW_TODO_LIST });
    await user.type(within(sheet).getByRole('textbox', { name: 'Название' }), 'Ремонт');
    await user.click(within(sheet).getByRole('button', { name: 'Готово' }));

    await waitFor(() => {
      expect(shown()).toEqual([
        'listChecks/blue+shared · Дом, Общий0',
        'listChecks/blue+shared · Ремонт, Общий0',
      ]);
    });
    await waitFor(() => {
      expect(syncServer.operations('list')).toHaveLength(1);
    });
    expect(syncServer.operations('list')[0]?.fields).toMatchObject({
      name: 'Ремонт',
      kind: 'TODO',
      visibility: 'SHARED',
    });
  });
});

describe('Back from a List', () => {
  const groceries = listRow(1, 'Супермаркет', 'SHOPPING');
  const mashas = childListRow(6, 'Школа', 'TODO');

  beforeEach(() => {
    syncServer.seed('child', [masha]);
    syncServer.seed('list', [groceries, mashas]);
    syncServer.seed('pin', [pinRow(1, groceries.id)]);
  });

  it('goes to «Списки» from a List opened there', async () => {
    const user = userEvent.setup();
    const app = renderApp('/lists');
    await user.click(await screen.findByRole('link', { name: /Супермаркет/ }));
    await screen.findByRole('heading', { level: 1, name: 'Супермаркет' });

    expect(backLink()).toHaveAccessibleName('Списки');
    await user.click(backLink());
    expect(app.location()).toBe('/lists');
  });

  it('goes to Home from a List opened there', async () => {
    const user = userEvent.setup();
    const app = renderApp('/');
    const pinned = await screen.findByRole('region', { name: 'Закреплённые' });
    await user.click(await within(pinned).findByRole('link', { name: /Супермаркет/ }));
    await screen.findByRole('heading', { level: 1, name: 'Супермаркет' });

    expect(backLink()).toHaveAccessibleName('Семья');
    await user.click(backLink());
    expect(app.location()).toBe('/');
  });

  it('goes to «Списки» from a List opened directly (a push message, a typed URL)', async () => {
    const user = userEvent.setup();
    const app = renderApp(`/lists/${groceries.id}`);
    await screen.findByRole('heading', { level: 1, name: 'Супермаркет' });

    expect(backLink()).toHaveAccessibleName('Списки');
    await user.click(backLink());
    expect(app.location()).toBe('/lists');
  });

  it('goes to «Списки» from a List reached back from its settings', async () => {
    const user = userEvent.setup();
    renderApp(`/lists/${groceries.id}/settings`);
    await screen.findByRole('heading', { level: 1, name: 'Настройки списка' });

    expect(backLink()).toHaveAccessibleName('Супермаркет');
    await user.click(backLink());
    await screen.findByRole('heading', { level: 1, name: 'Супермаркет' });
    expect(backLink()).toHaveAccessibleName('Списки');
  });

  it('keeps going to the Child page from a Child list opened directly', async () => {
    renderApp(`/lists/${mashas.id}`);
    await screen.findByRole('heading', { level: 1, name: 'Школа' });

    await waitFor(() => {
      expect(backLink()).toHaveAccessibleName('Маша');
    });
    expect(backLink()).toHaveAttribute('href', `/children/${masha.id}`);
  });
});

describe('Back from a List opened from Home, after an inner screen', () => {
  const groceries = listRow(1, 'Супермаркет', 'SHOPPING');
  const chores = listRow(5, 'Дом', 'TODO');

  beforeEach(() => {
    syncServer.seed('list', [groceries, chores]);
    syncServer.seed('pin', [pinRow(1, groceries.id), pinRow(2, chores.id)]);
    syncServer.seed('item', [
      itemRow(1, groceries.id, 'Молоко'),
      itemRow(2, chores.id, 'Полить цветы', { done: true }),
    ]);
  });

  /** Taps back until the List screen named `name` is shown. */
  async function backTo(user: UserEvent, name: string) {
    while (screen.queryByRole('heading', { level: 1, name }) === null) {
      await user.click(backLink());
      await waitFor(() => {
        expect(screen.getAllByRole('heading', { level: 1 })).toHaveLength(1);
      });
    }
  }

  it.each<[string, string, (user: UserEvent) => Promise<void>]>([
    [
      'its settings and their «Категории»',
      'Супермаркет',
      async (user) => {
        await pickFromMoreMenu(user, 'Настройки');
        await user.click(await screen.findByRole('link', { name: 'Категории' }));
        await screen.findByRole('heading', { level: 1, name: 'Категории' });
      },
    ],
    [
      'an Item',
      'Супермаркет',
      async (user) => {
        await user.click(await screen.findByRole('textbox', { name: 'Товар «Молоко»' }));
        await user.click(screen.getByRole('link', { name: 'Подробнее' }));
        await waitFor(() => {
          expect(screen.queryByRole('heading', { level: 1, name: 'Супермаркет' })).toBeNull();
        });
      },
    ],
    [
      '«Выполненные ранее» and an Item there',
      'Дом',
      async (user) => {
        await user.click(await screen.findByRole('link', { name: 'Выполненные ранее' }));
        await screen.findByRole('heading', { level: 1, name: 'Выполненные ранее' });
        await user.click(await screen.findByRole('link', { name: 'Полить цветы' }));
        await waitFor(() => {
          expect(screen.queryByRole('heading', { level: 1, name: 'Выполненные ранее' })).toBeNull();
        });
      },
    ],
  ])('still goes to Home after %s', async (_, name, visit) => {
    const user = userEvent.setup();
    const app = renderApp('/');
    const section = await screen.findByRole('region', { name: 'Закреплённые' });
    await user.click(await within(section).findByRole('link', { name: new RegExp(name) }));
    await screen.findByRole('heading', { level: 1, name });

    await visit(user);
    await backTo(user, name);

    expect(backLink()).toHaveAccessibleName('Семья');
    await user.click(backLink());
    expect(app.location()).toBe('/');
  });

  it('passes on where the List was opened from only among its screens, not to the screen it leaves for', async () => {
    const user = userEvent.setup();
    const app = renderApp('/');
    const section = await screen.findByRole('region', { name: 'Закреплённые' });
    await user.click(await within(section).findByRole('link', { name: /Супермаркет/ }));
    await screen.findByRole('heading', { level: 1, name: 'Супермаркет' });
    await pickFromMoreMenu(user, 'Настройки');
    await screen.findByRole('heading', { level: 1, name: 'Настройки списка' });
    expect(app.router.state.location.state).toEqual({ listOpenedFrom: 'home' });

    await backTo(user, 'Супермаркет');
    await user.click(backLink());

    expect(app.location()).toBe('/');
    expect(app.router.state.location.state).toBeNull();
  });
});

describe('Deleting a List', () => {
  const groceries = listRow(1, 'Супермаркет', 'SHOPPING');

  beforeEach(() => {
    syncServer.seed('list', [groceries]);
    syncServer.seed('pin', [pinRow(1, groceries.id)]);
  });

  async function deleteFromSettings(user: UserEvent) {
    await pickFromMoreMenu(user, 'Настройки');
    await user.click(await screen.findByRole('button', { name: 'Удалить список' }));
    await user.click(within(screen.getByRole('dialog')).getByRole('button', { name: 'Удалить' }));
  }

  it('goes to Home for a List opened from Home', async () => {
    const user = userEvent.setup();
    const app = renderApp('/');
    const pinned = await screen.findByRole('region', { name: 'Закреплённые' });
    await user.click(await within(pinned).findByRole('link', { name: /Супермаркет/ }));
    await screen.findByRole('heading', { level: 1, name: 'Супермаркет' });

    await deleteFromSettings(user);

    await waitFor(() => {
      expect(app.location()).toBe('/');
    });
  });

  it.each([
    ['opened from «Списки»', '/lists'],
    ['opened directly', `/lists/${groceries.id}`],
  ])('goes to «Списки» for a List %s', async (_, start) => {
    const user = userEvent.setup();
    const app = renderApp(start);
    if (start === '/lists') {
      await user.click(await screen.findByRole('link', { name: /Супермаркет/ }));
    }
    await screen.findByRole('heading', { level: 1, name: 'Супермаркет' });

    await deleteFromSettings(user);

    await waitFor(() => {
      expect(app.location()).toBe('/lists');
    });
  });
});

describe('A toast on the tab screens', () => {
  const groceries = listRow(1, 'Супермаркет', 'SHOPPING');

  /**
   * The toast's floating frame, which sets how far above the window's bottom it sits: jsdom lays
   * nothing out, so whether its bottom padding keeps clear of the tab bar (`pb-tab-bar-*`) is the
   * one thing a test can see of its position.
   */
  async function aboveTabBar(message?: RegExp) {
    const alert =
      message === undefined
        ? await screen.findByRole('alert')
        : (await screen.findByText(message)).closest('[role="alert"]');
    const frame = alert?.parentElement ?? null;
    if (frame === null) throw new Error('no toast frame');
    return /\bpb-tab-bar-/.test(frame.className);
  }

  it('sits above the tab bar on «Списки» and «Главная», and at the bottom on other screens', async () => {
    syncServer.seed('list', [groceries]);
    syncServer.rejectWhen((op) => op.table === 'list' && { code: 'list.owner_only' });
    const user = userEvent.setup();
    await listsScreen();

    await user.click(
      within(screen.getByRole('banner')).getByRole('button', { name: 'Новый список покупок' }),
    );
    const sheet = screen.getByRole('dialog', { name: 'Новый список покупок' });
    await user.type(within(sheet).getByRole('textbox', { name: 'Название' }), 'Ремонт');
    await user.click(within(sheet).getByRole('button', { name: 'Готово' }));

    expect(await aboveTabBar()).toBe(true);

    await user.click(await screen.findByRole('link', { name: /Супермаркет/ }));
    await screen.findByRole('heading', { level: 1, name: 'Супермаркет' });
    expect(await aboveTabBar()).toBe(false);

    await user.click(within(screen.getByRole('banner')).getByRole('link', { name: 'Списки' }));
    await screen.findByRole('radiogroup', { name: 'Вид' });
    await user.click(within(shownTabBar()).getByRole('link', { name: 'Главная' }));
    await screen.findByRole('heading', { level: 1, name: 'Семья' });
    expect(await aboveTabBar()).toBe(true);
  });

  it('sits above the tab bar for an upcoming tile on Home too', async () => {
    const user = userEvent.setup();
    renderApp('/');
    const section = await screen.findByRole('region', { name: 'Разделы' });

    await user.click(within(section).getByRole('button', { name: 'Ссылки, скоро' }));

    expect(await aboveTabBar(/^Скоро/)).toBe(true);
  });
});
