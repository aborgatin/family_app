import { screen, waitFor, within } from '@testing-library/react';
import userEvent, { type UserEvent } from '@testing-library/user-event';
import { http, HttpResponse } from 'msw';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { anna, moduleChoiceRow, sessionHandler } from '@/test/fixtures';
import { backLink } from '@/test/navBar';
import { network } from '@/test/network';
import { renderApp } from '@/test/renderApp';
import { sectionNames } from '@/test/sections';
import { server } from '@/test/server';
import { NEW_KEY, shortcutKeysServer, type ShortcutKeyFixture } from '@/test/shortcutKeys';
import { syncServer } from '@/test/syncServer';

// Shortcut keys in Settings (spec #235, ticket #266): the screen «Команда «В Семью»» with the
// Member's keys, a new one shown once, and revoking; and when its row shows in «Настройки».

const TITLE = 'Команда «В Семью»';
const SCREEN = '/settings/shortcut';
const NO_CONNECTION = 'Нет связи с сервером. Проверьте интернет и попробуйте ещё раз.';

// 18:20 in Moscow, where every test runs.
const NOW = new Date('2026-12-22T15:20:00Z');
const phone: ShortcutKeyFixture = {
  id: 'phone',
  name: 'iPhone Ани',
  createdAt: '2026-12-12T09:05:00Z',
  lastUsedAt: '2026-12-21T09:05:00Z',
};
const pad: ShortcutKeyFixture = {
  id: 'pad',
  name: 'iPad',
  createdAt: '2026-12-22T09:05:00Z',
  lastUsedAt: null,
};

beforeEach(() => {
  vi.useFakeTimers({ toFake: ['Date'], now: NOW });
  document.cookie = 'XSRF-TOKEN=token-from-server';
  server.use(sessionHandler({ bootstrapRequired: false, member: anna }).handler);
});
afterEach(() => {
  vi.useRealTimers();
  vi.restoreAllMocks();
  document.cookie = 'XSRF-TOKEN=; expires=Thu, 01 Jan 1970 00:00:00 GMT';
});

function withKeys(...keys: ShortcutKeyFixture[]) {
  const fake = shortcutKeysServer(keys);
  server.use(...fake.handlers);
  return fake;
}

const keysGroup = () => screen.findByRole('region', { name: 'Ключи' });

/** Opens «Новый ключ» and returns its sheet. */
async function newKeySheet(user: UserEvent) {
  await user.click(within(await keysGroup()).getByRole('button', { name: 'Новый ключ' }));
  return screen.findByRole('dialog', { name: 'Новый ключ' });
}

async function createKey(user: UserEvent, name: string) {
  const sheet = await newKeySheet(user);
  await user.type(within(sheet).getByRole('textbox', { name: 'Устройство' }), name);
  await user.click(within(sheet).getByRole('button', { name: 'Готово' }));
  return screen.findByRole('region', { name: 'Новый ключ' });
}

describe('Settings «Команда «В Семью»»', () => {
  it('lists the keys with when each was created and last used', async () => {
    withKeys(pad, phone);
    renderApp(SCREEN);

    const group = await keysGroup();
    expect(await within(group).findByRole('button', { name: /^iPhone Ани/ })).toHaveTextContent(
      'Создан 12 дек. · использован вчера в 12:05',
    );
    expect(within(group).getByRole('button', { name: /^iPad/ })).toHaveTextContent(
      'Создан сегодня · ещё не использован',
    );
    expect(backLink()).toHaveAccessibleName('Настройки');
  });

  it('with no keys offers to make one, and says what they are for', async () => {
    renderApp(SCREEN);

    const group = await keysGroup();
    expect(within(group).getAllByRole('button')).toHaveLength(1);
    expect(within(group).getByRole('button', { name: 'Новый ключ' })).toBeInTheDocument();
    expect(within(group).getByText(/из меню «Поделиться»/)).toBeInTheDocument();
  });

  it('shows a new key once, to copy', async () => {
    const user = userEvent.setup();
    withKeys(phone);
    const writeText = vi.fn<(text: string) => Promise<void>>(() => Promise.resolve());
    vi.spyOn(navigator.clipboard, 'writeText').mockImplementation(writeText);
    const app = renderApp(SCREEN);

    const created = await createKey(user, ' iPad ');

    expect(sectionNames()).toEqual(['Новый ключ', 'Ключи']);
    expect(within(created).getByText(NEW_KEY)).toBeInTheDocument();
    expect(within(created).getByText(/Ключ виден только сейчас/)).toBeInTheDocument();
    expect(
      within(await keysGroup()).getByRole('button', { name: /^iPad.*ещё не использован/ }),
    ).toBeInTheDocument();
    await user.click(within(created).getByRole('button', { name: 'Скопировать' }));
    expect(await within(created).findByText('Ключ скопирован')).toBeInTheDocument();
    expect(writeText).toHaveBeenCalledWith(NEW_KEY);

    // Left and opened again: the key is in the list, its text nowhere.
    await user.click(backLink());
    await user.click(await screen.findByRole('link', { name: TITLE }));
    expect(
      await within(await keysGroup()).findByRole('button', { name: /^iPad/ }),
    ).toBeInTheDocument();
    expect(app.location()).toBe(SCREEN);
    expect(screen.queryByText(NEW_KEY)).not.toBeInTheDocument();
  });

  it('a key needs the name of its device', async () => {
    const user = userEvent.setup();
    renderApp(SCREEN);

    const sheet = await newKeySheet(user);
    // Not in the field: a phone's keyboard stays closed until it is tapped.
    expect(sheet).toHaveFocus();

    expect(within(sheet).getByRole('button', { name: 'Готово' })).toBeDisabled();
    await user.type(within(sheet).getByRole('textbox', { name: 'Устройство' }), '  ');
    expect(within(sheet).getByRole('button', { name: 'Готово' })).toBeDisabled();
  });

  it('says so when a key can’t be created, and keeps the name', async () => {
    const user = userEvent.setup();
    renderApp(SCREEN);
    const sheet = await newKeySheet(user);
    const name = within(sheet).getByRole('textbox', { name: 'Устройство' });
    await user.type(name, 'iPhone');

    network.goOffline();
    await user.click(within(sheet).getByRole('button', { name: 'Готово' }));

    expect(await within(sheet).findByText(NO_CONNECTION)).toBeInTheDocument();
    expect(name).toHaveValue('iPhone');
  });

  it('revokes a key after asking', async () => {
    const user = userEvent.setup();
    const fake = withKeys(pad, phone);
    renderApp(SCREEN);

    const group = await keysGroup();
    await user.click(await within(group).findByRole('button', { name: /^iPhone Ани/ }));
    const question = await screen.findByRole('dialog', { name: 'Отозвать ключ „iPhone Ани“?' });
    expect(within(question).getByText(/сразу перестанет/)).toBeInTheDocument();
    expect(fake.revoked).toEqual([]);
    await user.click(within(question).getByRole('button', { name: 'Отозвать' }));

    await waitFor(() => {
      expect(within(group).queryByText('iPhone Ани')).not.toBeInTheDocument();
    });
    expect(fake.revoked).toEqual(['phone']);
    expect(within(group).getByRole('button', { name: /^iPad/ })).toBeInTheDocument();
  });

  it('a new key revoked at once is no longer shown', async () => {
    const user = userEvent.setup();
    renderApp(SCREEN);
    await createKey(user, 'iPad');

    await user.click(within(await keysGroup()).getByRole('button', { name: /^iPad/ }));
    await user.click(await screen.findByRole('button', { name: 'Отозвать' }));

    await waitFor(() => {
      expect(screen.queryByText(NEW_KEY)).not.toBeInTheDocument();
    });
  });

  it('keeps the key and says so when revoking fails', async () => {
    const user = userEvent.setup();
    withKeys(phone);
    renderApp(SCREEN);
    const group = await keysGroup();
    await user.click(await within(group).findByRole('button', { name: /^iPhone Ани/ }));
    const question = await screen.findByRole('dialog');

    network.goOffline();
    await user.click(within(question).getByRole('button', { name: 'Отозвать' }));

    expect(await within(group).findByText(NO_CONNECTION)).toBeInTheDocument();
    expect(within(group).getByRole('button', { name: /^iPhone Ани/ })).toBeInTheDocument();
  });

  it('needs a connection: without the server it says so, and «Повторить» loads it', async () => {
    const user = userEvent.setup();
    withKeys(phone);
    server.use(http.get('/api/shortcut-keys', () => HttpResponse.error(), { once: true }));
    renderApp(SCREEN);

    expect(await screen.findByText(NO_CONNECTION)).toBeInTheDocument();
    expect(screen.queryByText('Новый ключ')).not.toBeInTheDocument();
    await user.click(screen.getByRole('button', { name: 'Повторить' }));

    expect(
      await within(await keysGroup()).findByRole('button', { name: /^iPhone Ани/ }),
    ).toBeInTheDocument();
  });
});

describe('the row «Команда «В Семью»» in «Настройки»', () => {
  const row = () => screen.queryByRole('link', { name: TITLE });

  it('shows while «Ссылки» is on, without any key, and opens the screen', async () => {
    const user = userEvent.setup();
    syncServer.seed('module_choice', [moduleChoiceRow('links', { shown: true })]);
    const app = renderApp('/settings');

    await user.click(await screen.findByRole('link', { name: TITLE }));

    expect(await screen.findByRole('heading', { level: 1, name: TITLE })).toBeInTheDocument();
    expect(app.location()).toBe(SCREEN);
  });

  it('shows with «Ссылки» off while the Member has a key', async () => {
    withKeys(phone);
    renderApp('/settings');

    expect(await screen.findByRole('link', { name: TITLE })).toBeInTheDocument();
  });

  it('is not there with «Ссылки» off and no key', async () => {
    let answered = false;
    server.use(
      http.get('/api/shortcut-keys', () => {
        answered = true;
        return HttpResponse.json([]);
      }),
    );
    renderApp('/settings');

    await screen.findByRole('link', { name: 'Главный экран' });
    await waitFor(() => {
      expect(answered).toBe(true);
    });
    // Let the screen take the answer in.
    await new Promise((resolve) => setTimeout(resolve, 0));
    expect(row()).not.toBeInTheDocument();
  });
});
