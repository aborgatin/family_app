import { act, screen, waitFor, within } from '@testing-library/react';
import type { UserEvent } from '@testing-library/user-event';
import { http, HttpResponse } from 'msw';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import {
  anna,
  categoryRow,
  invitesHandler,
  itemRow,
  listRow,
  membersHandler,
  pinRow,
  sessionHandler,
} from '@/test/fixtures';
import { watchPage } from '@/test/dom';
import { fakeTimeUser, pass } from '@/test/fakeTime';
import { bringToForeground } from '@/test/foreground';
import { askToDeleteFromHome, expectNoToday, expectToday, pinnedSection } from '@/test/home';
import { confirmDelete } from '@/test/listMenu';
import { findMessage } from '@/test/messages';
import { beef, recipeRow } from '@/test/recipes';
import { renderApp } from '@/test/renderApp';
import { server } from '@/test/server';
import { reconnect, syncServer } from '@/test/syncServer';
import { updatingApp } from '@/test/updatingApp';

// «Отменить» after deleting a List (spec #285, ticket #287): the List looks deleted at once, and
// the server hears of it 7 seconds later. Anna is the Member on this device and the Lists' Owner.

const groceries = listRow(1, 'Продукты', 'SHOPPING');
const market = listRow(2, 'Рынок', 'SHOPPING');

const GROCERIES_DELETED = 'Список „Продукты“ удалён';
const MARKET_DELETED = 'Список „Рынок“ удалён';
const REJECTED = 'Не удалось сохранить: это может сделать только владелец списка';
const NO_SUCH_LIST = 'Такого списка нет: возможно, его удалили.';

beforeEach(() => {
  vi.useFakeTimers({
    toFake: ['setTimeout', 'clearTimeout', 'Date'],
    shouldAdvanceTime: true,
    now: new Date(2026, 10, 10, 12, 0),
  });
  document.cookie = 'XSRF-TOKEN=token-from-server';
  server.use(sessionHandler({ bootstrapRequired: false, member: anna }).handler);
  syncServer.seed('list', [groceries, market]);
  syncServer.seed('pin', [pinRow(1, groceries.id), pinRow(2, market.id)]);
});
afterEach(() => {
  vi.useRealTimers();
  vi.unstubAllGlobals();
  vi.restoreAllMocks();
});

/** Opens the List from Home and deletes it from its «⋯». */
async function deleteList(user: UserEvent, name: string) {
  await askToDeleteFromHome(user, name);
  await confirmDelete(user);
}

async function press(user: UserEvent, message: string, button: string) {
  await user.click(within(await findMessage(message)).getByRole('button', { name: button }));
}

/** Logs out in the Member's profile; the server answers once `answered` is. */
async function logOut(
  user: UserEvent,
  app: ReturnType<typeof renderApp>,
  answered: Promise<void> = Promise.resolve(),
) {
  server.use(
    membersHandler([anna]),
    invitesHandler([]),
    http.post('/api/auth/logout', async () => {
      await answered;
      return new HttpResponse(null, { status: 204 });
    }),
  );
  await act(() => app.router.navigate('/settings/profile'));
  await user.click(await screen.findByRole('button', { name: 'Выйти' }));
  await user.click(
    within(await screen.findByRole('dialog')).getByRole('button', { name: 'Выйти' }),
  );
}

/** The server ends the session: the next sync hears of it. */
function endSession() {
  server.use(
    http.get('/api/sync/pull', () =>
      HttpResponse.json({ code: 'auth.required', params: {} }, { status: 401 }),
    ),
  );
}

function deletes() {
  return syncServer.operations('list').map(({ op, id }) => `${op} ${id}`);
}

/**
 * Collects every text matching `pattern` that is on the screen at any moment from now on, until
 * `stop()`.
 */
function watchFor(pattern: RegExp) {
  const seen: string[] = [];
  const stop = watchPage((added) => {
    for (const { textContent } of [document.body, ...added]) {
      const found = pattern.exec(textContent ?? '');
      if (found !== null) seen.push(found[0]);
    }
  });
  return { seen, stop };
}

describe('After deleting a List', () => {
  it('says so on the screen the app went back to, and tells the server after 7 seconds, once', async () => {
    const user = fakeTimeUser();
    const app = renderApp('/');

    await deleteList(user, 'Продукты');

    const message = await findMessage(GROCERIES_DELETED);
    expect(app.location()).toBe('/');
    expect(
      within(message)
        .getAllByRole('button')
        .map((button) => button.getAttribute('aria-label') ?? button.textContent),
    ).toEqual(['Отменить', 'Закрыть']);
    expect(await screen.findByRole('link', { name: /Рынок/ })).toBeInTheDocument();
    expect(screen.queryByRole('link', { name: /Продукты/ })).not.toBeInTheDocument();

    await pass(6_000);
    expect(screen.getByText(GROCERIES_DELETED)).toBeInTheDocument();
    expect(deletes()).toEqual([]);

    await pass(1_000);
    await waitFor(() => {
      expect(deletes()).toEqual([`delete ${groceries.id}`]);
    });
    expect(screen.queryByText(GROCERIES_DELETED)).not.toBeInTheDocument();
    await pass(10_000);
    expect(deletes()).toEqual([`delete ${groceries.id}`]);
    expect(screen.queryByRole('link', { name: /Продукты/ })).not.toBeInTheDocument();
  });

  it('tells the server at once on ⓧ', async () => {
    const user = fakeTimeUser();
    renderApp('/');
    await deleteList(user, 'Продукты');

    await press(user, GROCERIES_DELETED, 'Закрыть');

    await waitFor(() => {
      expect(deletes()).toEqual([`delete ${groceries.id}`]);
    });
    expect(screen.queryByText(GROCERIES_DELETED)).not.toBeInTheDocument();
    await pass(10_000);
    expect(deletes()).toHaveLength(1);
  });

  it('keeps the delete with no connection, and sends it once the server is back', async () => {
    const user = fakeTimeUser();
    renderApp('/');
    await screen.findByRole('link', { name: /Продукты/ });
    syncServer.goOffline();
    await deleteList(user, 'Продукты');
    await findMessage(GROCERIES_DELETED);
    await pass(8_000);
    // Sending it was tried, and failed.
    expect(await screen.findByRole('button', { name: 'Нет связи с сервером' })).toBeInTheDocument();
    expect(screen.queryByText(GROCERIES_DELETED)).not.toBeInTheDocument();
    expect(screen.queryByRole('link', { name: /Продукты/ })).not.toBeInTheDocument();

    syncServer.goOnline();
    reconnect();

    await waitFor(() => {
      expect(deletes()).toEqual([`delete ${groceries.id}`]);
    });
  });

  it('never shows the List again, nor that it is gone, on the way', async () => {
    const user = fakeTimeUser();
    renderApp('/');
    const question = await askToDeleteFromHome(user, 'Продукты');
    const missing = watchFor(/Такого списка нет/);
    // As in a browser: `act` would show the List's end and the way back as one change.
    vi.stubGlobal('IS_REACT_ACT_ENVIRONMENT', false);
    within(question).getByRole('button', { name: 'Удалить' }).click();
    await findMessage(GROCERIES_DELETED);
    await screen.findByRole('link', { name: /Рынок/ });
    missing.stop();
    vi.unstubAllGlobals();
    expect(missing.seen).toEqual([]);

    const row = watchFor(/Продукты(?!“)/);
    await press(user, GROCERIES_DELETED, 'Закрыть');
    await waitFor(() => {
      expect(syncServer.row('list', groceries.id)).toBeUndefined();
    });
    await pass(1_000);
    row.stop();
    expect(row.seen).toEqual([]);
  });

  it('keeps the message and its time while the Member moves between screens', async () => {
    const user = fakeTimeUser();
    renderApp('/');
    await deleteList(user, 'Продукты');
    await findMessage(GROCERIES_DELETED);
    await pass(3_000);

    await user.click(await screen.findByRole('link', { name: /Рынок/ }));
    await screen.findByRole('heading', { level: 1, name: 'Рынок' });
    expect(screen.getByText(GROCERIES_DELETED)).toBeInTheDocument();
    expect(deletes()).toEqual([]);

    await pass(4_000);
    await waitFor(() => {
      expect(deletes()).toEqual([`delete ${groceries.id}`]);
    });
    expect(screen.queryByText(GROCERIES_DELETED)).not.toBeInTheDocument();
  });

  it('finishes the first delete at once when a second List is deleted, and «Отменить» is for the second', async () => {
    const user = fakeTimeUser();
    renderApp('/');
    await deleteList(user, 'Продукты');
    await findMessage(GROCERIES_DELETED);
    await pass(3_000);
    await deleteList(user, 'Рынок');

    await findMessage(MARKET_DELETED);
    expect(screen.queryByText(GROCERIES_DELETED)).not.toBeInTheDocument();
    await waitFor(() => {
      expect(deletes()).toEqual([`delete ${groceries.id}`]);
    });
    // The second has its own 7 seconds.
    await pass(5_000);
    await press(user, MARKET_DELETED, 'Отменить');

    expect(await screen.findByRole('link', { name: /Рынок/ })).toBeInTheDocument();
    expect(screen.queryByRole('link', { name: /Продукты/ })).not.toBeInTheDocument();
    await pass(10_000);
    expect(deletes()).toEqual([`delete ${groceries.id}`]);
  });
});

describe('«Отменить» after deleting a List', () => {
  it.each([
    ['', false],
    [' with no connection', true],
  ])(
    'brings back the List with its Items, Categories and Pin, and sends nothing%s',
    async (_, offline) => {
      const dairy = categoryRow(1, groceries.id, 'Молочное', 1);
      syncServer.seed('category', [dairy]);
      syncServer.seed('item', [itemRow(1, groceries.id, 'Кефир', { categoryId: dairy.id })]);
      const user = fakeTimeUser();
      renderApp('/');
      await screen.findByRole('link', { name: /Продукты/ });
      if (offline) syncServer.goOffline();
      await deleteList(user, 'Продукты');
      await findMessage(GROCERIES_DELETED);
      await pass(5_000);

      await press(user, GROCERIES_DELETED, 'Отменить');

      expect(screen.queryByText(GROCERIES_DELETED)).not.toBeInTheDocument();
      await user.click(
        await within(await pinnedSection()).findByRole('link', { name: /Продукты/ }),
      );
      expect(await screen.findByDisplayValue('Кефир')).toBeInTheDocument();
      expect(screen.getByRole('region', { name: 'Молочное' })).toBeInTheDocument();

      await pass(10_000);
      if (offline) {
        syncServer.goOnline();
        const pulls = syncServer.pulls.length;
        reconnect();
        await waitFor(() => {
          expect(syncServer.pulls.length).toBeGreaterThan(pulls);
        });
      }
      expect(syncServer.pushes).toEqual([]);
      expect(screen.getByRole('heading', { level: 1, name: 'Продукты' })).toBeInTheDocument();
    },
  );
});

describe('While a List’s delete can be undone', () => {
  it('its Items are not in «Сегодня»', async () => {
    const chores = listRow(3, 'Дела', 'TODO');
    syncServer.seed('list', [chores]);
    syncServer.seed('pin', [pinRow(3, chores.id)]);
    syncServer.seed('item', [itemRow(1, chores.id, 'Полить цветы', { dueDate: '2026-11-10' })]);
    const user = fakeTimeUser();
    renderApp('/');
    await expectToday(['○ Полить цветыСегодня · Дела']);

    await deleteList(user, 'Дела');
    await findMessage('Список „Дела“ удалён');
    await expectNoToday('Рынок');

    await press(user, 'Список „Дела“ удалён', 'Отменить');
    await expectToday(['○ Полить цветыСегодня · Дела']);
  });

  it('a Recipe doesn’t offer it', async () => {
    const goulash = recipeRow('Гуляш', { ingredients: [beef] });
    syncServer.seed('list', [listRow(4, 'Аптека', 'SHOPPING')]);
    syncServer.seed('recipe', [goulash]);
    const user = fakeTimeUser();
    const app = renderApp('/');
    await deleteList(user, 'Продукты');
    await findMessage(GROCERIES_DELETED);

    await act(() => app.router.navigate(`/recipes/${goulash.id}`));
    await user.click(await screen.findByRole('button', { name: 'В покупки' }));
    const sheet = await screen.findByRole('dialog', { name: 'В покупки' });

    expect(await within(sheet).findByText('Рынок')).toBeInTheDocument();
    expect(within(sheet).getByText('Аптека')).toBeInTheDocument();
    expect(within(sheet).queryByText('Продукты')).not.toBeInTheDocument();
  });

  it.each([
    ['its address', ''],
    ['the address of its settings', '/settings'],
    ['the address of its Item', `/items/${itemRow(1, groceries.id, 'Кефир').id}`],
  ])('%s says there is no such List', async (_, path) => {
    syncServer.seed('item', [itemRow(1, groceries.id, 'Кефир')]);
    const user = fakeTimeUser();
    const app = renderApp('/');
    await deleteList(user, 'Продукты');
    await findMessage(GROCERIES_DELETED);

    await act(() => app.router.navigate(`/lists/${groceries.id}${path}`));

    expect(await screen.findByText(NO_SUCH_LIST)).toBeInTheDocument();
  });
});

describe('The time to undo a List’s delete, with the app in the background', () => {
  /** The phone stops the app's timers there; only the clock goes on. */
  function inBackground(ms: number) {
    vi.setSystemTime(Date.now() + ms);
    bringToForeground();
  }

  it('is up on return after 7 seconds', async () => {
    const user = fakeTimeUser();
    renderApp('/');
    await deleteList(user, 'Продукты');
    await findMessage(GROCERIES_DELETED);

    inBackground(7_000);

    expect(screen.queryByText(GROCERIES_DELETED)).not.toBeInTheDocument();
    await waitFor(() => {
      expect(deletes()).toEqual([`delete ${groceries.id}`]);
    });
  });

  it('goes on with what is left on an earlier return', async () => {
    const user = fakeTimeUser();
    renderApp('/');
    await deleteList(user, 'Продукты');
    await findMessage(GROCERIES_DELETED);

    inBackground(4_000);
    expect(screen.getByText(GROCERIES_DELETED)).toBeInTheDocument();
    expect(deletes()).toEqual([]);

    await pass(3_000);
    await waitFor(() => {
      expect(deletes()).toEqual([`delete ${groceries.id}`]);
    });
  });
});

describe('A new version of the app, while a List’s delete can be undone', () => {
  let update: ReturnType<typeof updatingApp>;
  beforeEach(() => {
    update = updatingApp();
  });
  afterEach(() => {
    update.stop();
  });

  /** The Member comes back `ms` after leaving; the update hears of it before the delete does. */
  function returnAfter(ms: number) {
    update.hide();
    vi.setSystemTime(Date.now() + ms);
    update.show();
    bringToForeground();
  }

  /** «Продукты» is deleted, and the new version is ready for the next return to the app. */
  async function deleteWithUpdateReady(user: UserEvent) {
    const app = renderApp('/');
    await deleteList(user, 'Продукты');
    await findMessage(GROCERIES_DELETED);
    update.touch();
    update.newWorkerTakesOver();
    expect(update.reload).not.toHaveBeenCalled();
    return app;
  }

  it('waits on an earlier return, and for the next one after «Отменить»', async () => {
    const user = fakeTimeUser();
    await deleteWithUpdateReady(user);

    returnAfter(4_000);
    expect(update.reload).not.toHaveBeenCalled();
    update.touch();
    await press(user, GROCERIES_DELETED, 'Отменить');
    expect(await screen.findByRole('link', { name: /Продукты/ })).toBeInTheDocument();
    await pass(10_000);
    expect(update.reload).not.toHaveBeenCalled();

    returnAfter(1_000);
    expect(update.reload).toHaveBeenCalledTimes(1);
    expect(syncServer.pushes).toEqual([]);
  });

  it.each([
    ['after the 7 seconds', 7_000, 0],
    ['before them, once they are over', 5_000, 2_000],
  ])('comes on a return %s, when the delete is safe in the Outbox', async (_, away, left) => {
    const user = fakeTimeUser();
    const app = await deleteWithUpdateReady(user);
    syncServer.goOffline();

    returnAfter(away);
    act(() => {
      vi.advanceTimersByTime(left);
    });
    expect(screen.queryByText(GROCERIES_DELETED)).not.toBeInTheDocument();
    // It is being written.
    expect(update.reload).not.toHaveBeenCalled();
    await waitFor(() => {
      expect(update.reload).toHaveBeenCalledTimes(1);
    });

    app.unmount();
    syncServer.goOnline();
    renderApp('/');
    await waitFor(() => {
      expect(deletes()).toEqual([`delete ${groceries.id}`]);
    });
  });

  it('waits too when it arrives just after an earlier return', async () => {
    const user = fakeTimeUser();
    renderApp('/');
    await deleteList(user, 'Продукты');
    await findMessage(GROCERIES_DELETED);

    returnAfter(1_000);
    update.newWorkerTakesOver();

    expect(update.reload).not.toHaveBeenCalled();
    await pass(6_000);
    await waitFor(() => {
      expect(update.reload).toHaveBeenCalledTimes(1);
    });
  });

  it('waits for the second delete when the first is finished by it', async () => {
    const user = fakeTimeUser();
    renderApp('/');
    await deleteList(user, 'Продукты');
    await findMessage(GROCERIES_DELETED);
    await deleteList(user, 'Рынок');
    await findMessage(MARKET_DELETED);
    await waitFor(() => {
      expect(deletes()).toEqual([`delete ${groceries.id}`]);
    });

    update.newWorkerTakesOver();
    returnAfter(1_000);

    expect(update.reload).not.toHaveBeenCalled();
    expect(screen.getByText(MARKET_DELETED)).toBeInTheDocument();
  });

  it('comes on the next return after the Member logs out', async () => {
    const user = fakeTimeUser();
    const app = await deleteWithUpdateReady(user);

    await logOut(user, app);
    await screen.findByLabelText('Электронная почта');
    expect(update.reload).not.toHaveBeenCalled();

    returnAfter(1_000);
    expect(update.reload).toHaveBeenCalledTimes(1);
  });

  it('comes when a return finds the session ended', async () => {
    const user = fakeTimeUser();
    await deleteWithUpdateReady(user);
    endSession();

    returnAfter(1_000);
    expect(update.reload).not.toHaveBeenCalled();

    await screen.findByLabelText('Электронная почта');
    await waitFor(() => {
      expect(update.reload).toHaveBeenCalledTimes(1);
    });
  });

  it('comes after a return that finds the List deleted on another device', async () => {
    const user = fakeTimeUser();
    await deleteWithUpdateReady(user);
    syncServer.change('list', groceries.id, 'deleted');

    returnAfter(1_000);
    await pass(6_000);

    await waitFor(() => {
      expect(update.reload).toHaveBeenCalledTimes(1);
    });
    expect(deletes()).toEqual([]);
  });

  it('waits for the delete being written also when the app’s screens close', async () => {
    const user = fakeTimeUser();
    const app = await deleteWithUpdateReady(user);

    returnAfter(7_000);
    app.unmount();
    expect(update.reload).not.toHaveBeenCalled();

    await waitFor(() => {
      expect(update.reload).toHaveBeenCalledTimes(1);
    });
    renderApp('/');
    await waitFor(() => {
      expect(deletes()).toEqual([`delete ${groceries.id}`]);
    });
  });

  it('comes when the delete can’t be written, and the List is back', async () => {
    const user = fakeTimeUser();
    await deleteWithUpdateReady(user);
    // The Outbox can't take the operation.
    vi.spyOn(IDBObjectStore.prototype, 'add').mockImplementationOnce(() => {
      throw new DOMException('No space left', 'QuotaExceededError');
    });

    returnAfter(7_000);

    await waitFor(() => {
      expect(update.reload).toHaveBeenCalledTimes(1);
    });
    expect(await screen.findByRole('link', { name: /Продукты/ })).toBeInTheDocument();
    expect(deletes()).toEqual([]);
  });

  it('waits at an address this version doesn’t know, and comes there once the delete is over', async () => {
    const user = fakeTimeUser();
    const app = await deleteWithUpdateReady(user);

    await act(() => app.router.navigate('/new-screen'));
    expect(await screen.findByText('Обновляем приложение…')).toBeInTheDocument();
    expect(update.reload).not.toHaveBeenCalled();
    await pass(7_000);

    await waitFor(() => {
      expect(update.reload).toHaveBeenCalledTimes(1);
    });
    await waitFor(() => {
      expect(deletes()).toEqual([`delete ${groceries.id}`]);
    });
  });

  it('doesn’t come once the Member has left that address, until the next return', async () => {
    const user = fakeTimeUser();
    const app = await deleteWithUpdateReady(user);

    await act(() => app.router.navigate('/new-screen'));
    await screen.findByText('Обновляем приложение…');
    await act(() => app.router.navigate('/'));
    await pass(7_000);
    await waitFor(() => {
      expect(deletes()).toEqual([`delete ${groceries.id}`]);
    });
    expect(update.reload).not.toHaveBeenCalled();

    returnAfter(1_000);
    expect(update.reload).toHaveBeenCalledTimes(1);
  });
});

describe('A List whose delete could still be undone is kept', () => {
  it('when the app is closed and opened again', async () => {
    const user = fakeTimeUser();
    const app = renderApp('/');
    await deleteList(user, 'Продукты');
    await findMessage(GROCERIES_DELETED);

    app.unmount();
    await pass(10_000);
    renderApp('/');

    expect(await screen.findByRole('link', { name: /Продукты/ })).toBeInTheDocument();
    expect(screen.queryByText(GROCERIES_DELETED)).not.toBeInTheDocument();
    await pass(10_000);
    expect(syncServer.pushes).toEqual([]);
  });

  it('when the Member logs out, however long that takes', async () => {
    let answer = () => {
      // Replaced below, once the promise exists.
    };
    const answered = new Promise<void>((resolve) => {
      answer = resolve;
    });
    server.use(http.post('/api/auth/login', () => HttpResponse.json(anna)));
    const user = fakeTimeUser();
    const app = renderApp('/');
    await deleteList(user, 'Продукты');
    await findMessage(GROCERIES_DELETED);
    await logOut(user, app, answered);
    // The time would be up before the server answers; a delete made then would go with this sync.
    await pass(8_000);
    const pulls = syncServer.pulls.length;
    reconnect();
    await waitFor(() => {
      expect(syncServer.pulls.length).toBeGreaterThan(pulls);
    });
    expect(syncServer.pushes).toEqual([]);
    answer();

    await user.type(await screen.findByLabelText('Электронная почта'), anna.email);
    expect(screen.queryByText(GROCERIES_DELETED)).not.toBeInTheDocument();
    await user.type(screen.getByLabelText('Пароль'), 'secret123');
    await user.click(screen.getByRole('button', { name: 'Войти' }));

    expect(await screen.findByRole('link', { name: /Продукты/ })).toBeInTheDocument();
    await pass(10_000);
    expect(syncServer.pushes).toEqual([]);
  });

  it('when the session ends, and is there after logging in again', async () => {
    server.use(http.post('/api/auth/login', () => HttpResponse.json(anna)));
    const user = fakeTimeUser();
    renderApp('/');
    await deleteList(user, 'Продукты');
    await findMessage(GROCERIES_DELETED);

    endSession();
    bringToForeground();
    await user.type(await screen.findByLabelText('Электронная почта'), anna.email);
    expect(screen.queryByText(GROCERIES_DELETED)).not.toBeInTheDocument();
    await pass(10_000);
    server.use(...syncServer.handlers);
    await user.type(screen.getByLabelText('Пароль'), 'secret123');
    await user.click(screen.getByRole('button', { name: 'Войти' }));

    expect(await screen.findByRole('link', { name: /Продукты/ })).toBeInTheDocument();
    await pass(10_000);
    expect(syncServer.pushes).toEqual([]);
  });
});

describe('A List whose delete could still be undone', () => {
  it('is not deleted again when another device or tab deleted it meanwhile', async () => {
    const user = fakeTimeUser();
    renderApp('/');
    await deleteList(user, 'Продукты');
    await findMessage(GROCERIES_DELETED);

    syncServer.change('list', groceries.id, 'deleted');
    // Its Pin went with it; a List that arrives with the same pull shows that the pull is here.
    const pharmacy = listRow(3, 'Аптека', 'SHOPPING');
    syncServer.seed('list', [pharmacy]);
    syncServer.seed('pin', [pinRow(3, pharmacy.id)]);
    bringToForeground();
    expect(await screen.findByRole('link', { name: /Аптека/ })).toBeInTheDocument();

    // The next delete finishes this one, and is the only one sent.
    await deleteList(user, 'Рынок');
    await press(user, MARKET_DELETED, 'Закрыть');
    await waitFor(() => {
      expect(deletes()).toContain(`delete ${market.id}`);
    });
    expect(deletes()).toEqual([`delete ${market.id}`]);
  });
});

describe('A rejected delete of a List', () => {
  function rejectDeleting(id: string) {
    syncServer.rejectWhen((op) => op.id === id && { code: 'list.owner_only' });
  }

  it('brings the List back and says why', async () => {
    rejectDeleting(groceries.id);
    const user = fakeTimeUser();
    renderApp('/');
    await deleteList(user, 'Продукты');
    await press(user, GROCERIES_DELETED, 'Закрыть');

    expect(await findMessage(REJECTED)).toBeInTheDocument();
    expect(
      await within(await pinnedSection()).findByRole('link', { name: /Продукты/ }),
    ).toBeInTheDocument();
  });

  it('says why beside the message about another List, each with its own buttons', async () => {
    rejectDeleting(groceries.id);
    const user = fakeTimeUser();
    renderApp('/');
    await deleteList(user, 'Продукты');
    await findMessage(GROCERIES_DELETED);
    await deleteList(user, 'Рынок');

    const rejected = await findMessage(REJECTED);
    const deleted = await findMessage(MARKET_DELETED);
    expect(rejected).not.toBe(deleted);
    // One place on the screen holds both, so neither covers the other.
    expect(rejected.parentElement).toBe(deleted.parentElement);

    await press(user, MARKET_DELETED, 'Отменить');
    expect(await screen.findByRole('link', { name: /Рынок/ })).toBeInTheDocument();
    expect(screen.getByText(REJECTED)).toBeInTheDocument();
    await press(user, REJECTED, 'Закрыть');
    expect(screen.queryByText(REJECTED)).not.toBeInTheDocument();
  });

  it('is still explained when the time to undo the other delete is up', async () => {
    rejectDeleting(groceries.id);
    const user = fakeTimeUser();
    renderApp('/');
    await deleteList(user, 'Продукты');
    await findMessage(GROCERIES_DELETED);
    await deleteList(user, 'Рынок');
    await findMessage(REJECTED);

    await pass(7_000);
    await waitFor(() => {
      expect(deletes()).toEqual([`delete ${groceries.id}`, `delete ${market.id}`]);
    });

    expect(screen.getByText(REJECTED)).toBeInTheDocument();
  });

  it('is no longer explained once the Member deletes another List', async () => {
    rejectDeleting(groceries.id);
    const user = fakeTimeUser();
    renderApp('/');
    await deleteList(user, 'Продукты');
    await press(user, GROCERIES_DELETED, 'Закрыть');
    await findMessage(REJECTED);

    await deleteList(user, 'Рынок');

    await findMessage(MARKET_DELETED);
    expect(screen.queryByText(REJECTED)).not.toBeInTheDocument();
  });
});
