import { screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { http, HttpResponse } from 'msw';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { assistantsServer, MCP_ADDRESS, type ConnectionFixture } from '@/test/assistants';
import { anna, boris, invitesHandler, membersHandler, sessionHandler } from '@/test/fixtures';
import { backLink } from '@/test/navBar';
import { network } from '@/test/network';
import { renderApp } from '@/test/renderApp';
import { sectionNames } from '@/test/sections';
import { server } from '@/test/server';

// Settings «Ассистенты» (spec #167 "Settings «Ассистенты»", "UI and Copy"; ticket #172): the MCP
// address to copy, one row per connected Assistant with its last call, and «Отключить»; its own
// screen since #223.

const TITLE = 'Ассистенты';
const ABOUT =
  'Добавьте в Claude или ChatGPT коннектор с этим адресом и войдите своим логином. Ассистент будет видеть то же, что вы, и сможет добавлять и менять, но не удалять.';
const NO_CONNECTION = 'Нет связи с сервером. Проверьте интернет и попробуйте ещё раз.';

// 18:20 in Moscow, where every test runs.
const NOW = new Date('2026-12-20T15:20:00Z');
const claudeToday: ConnectionFixture = {
  assistant: 'CLAUDE',
  lastCall: '2026-12-20T15:20:00Z',
  medical: [],
};
const chatGptYesterday: ConnectionFixture = {
  assistant: 'CHATGPT',
  lastCall: '2026-12-19T09:05:00Z',
  medical: [],
};

beforeEach(() => {
  vi.useFakeTimers({ toFake: ['Date'], now: NOW });
  document.cookie = 'XSRF-TOKEN=token-from-server';
  server.use(sessionHandler({ bootstrapRequired: false, member: anna }).handler);
  server.use(membersHandler([anna, boris]), invitesHandler([]));
});
afterEach(() => {
  vi.useRealTimers();
  document.cookie = 'XSRF-TOKEN=; expires=Thu, 01 Jan 1970 00:00:00 GMT';
});

function connected(...connections: ConnectionFixture[]) {
  const fake = assistantsServer(connections);
  server.use(...fake.handlers);
  return fake;
}

const SCREEN = '/settings/assistants';

/** Waits for the screen to load (its address row shows), then returns its address group. */
async function addressGroup() {
  await screen.findByText('Адрес');
  return screen.getByRole('region', { name: /^Подключить/ });
}

/** Waits for the screen to load, then returns its group of connected Assistants. */
async function assistantsGroup() {
  await addressGroup();
  return screen.getByRole('region', { name: TITLE });
}

describe('Settings «Ассистенты»', () => {
  it('lists the connected Assistants first, then «Подключить ещё» with the address', async () => {
    connected(claudeToday);
    renderApp(SCREEN);

    const group = await addressGroup();
    expect(sectionNames()).toEqual([TITLE, 'Подключить ещё']);
    expect(
      within(screen.getByRole('region', { name: TITLE })).getByRole('button', { name: /Claude/ }),
    ).toBeInTheDocument();
    expect(within(group).getByText(MCP_ADDRESS)).toBeInTheDocument();
    expect(within(group).getByRole('button', { name: 'Скопировать' })).toBeInTheDocument();
    expect(within(group).getByText(ABOUT)).toBeInTheDocument();
  });

  it('with none connected (and no actions) has no Assistants group, and offers «Подключить»', async () => {
    renderApp(SCREEN);

    const group = await addressGroup();
    expect(sectionNames()).toEqual(['Подключить']);
    expect(within(group).getByText(MCP_ADDRESS)).toBeInTheDocument();
    expect(within(group).getByRole('button', { name: 'Скопировать' })).toBeInTheDocument();
    expect(within(group).getByText(ABOUT)).toBeInTheDocument();
  });

  it('goes back to «Настройки»', async () => {
    const user = userEvent.setup();
    const app = renderApp(SCREEN);
    await addressGroup();

    expect(backLink()).toHaveAccessibleName('Настройки');
    await user.click(backLink());

    expect(await screen.findByRole('heading', { level: 1, name: 'Настройки' })).toBeInTheDocument();
    expect(app.location()).toBe('/settings');
  });

  it('shows a connected Assistant with its last call', async () => {
    connected(claudeToday);
    renderApp(SCREEN);

    const region = await assistantsGroup();
    const row = await within(region).findByRole('button', { name: /Claude/ });
    expect(row).toHaveTextContent('Claude');
    expect(row).toHaveTextContent('Сегодня в 18:20');
  });

  it('shows «Медкарты: чтение» under an Assistant that may read Medical cards', async () => {
    connected({ ...claudeToday, medical: ['read'] }, chatGptYesterday);
    renderApp(SCREEN);

    const region = await assistantsGroup();
    expect(await within(region).findByRole('button', { name: /Claude/ })).toHaveTextContent(
      'Медкарты: чтение',
    );
    expect(within(region).getByRole('button', { name: /ChatGPT/ })).not.toHaveTextContent(
      'Медкарты',
    );
  });

  it('shows «Медкарты: чтение и запись» under an Assistant that may also write them', async () => {
    connected({ ...claudeToday, medical: ['read', 'write'] });
    renderApp(SCREEN);

    const region = await assistantsGroup();
    expect(await within(region).findByRole('button', { name: /Claude/ })).toHaveTextContent(
      'Медкарты: чтение и запись',
    );
  });

  it('shows two Assistants, each with its own last call', async () => {
    connected(chatGptYesterday, claudeToday);
    renderApp(SCREEN);

    const region = await assistantsGroup();
    expect(await within(region).findByRole('button', { name: /ChatGPT/ })).toHaveTextContent(
      'Вчера в 12:05',
    );
    expect(within(region).getByRole('button', { name: /Claude/ })).toHaveTextContent(
      'Сегодня в 18:20',
    );
  });

  it('shows an older last call by its day, and none before the first call', async () => {
    connected(
      { assistant: 'CLAUDE', lastCall: '2026-12-12T09:05:00Z', medical: [] },
      { assistant: 'CHATGPT', lastCall: null, medical: [] },
    );
    renderApp(SCREEN);

    const region = await assistantsGroup();
    expect(await within(region).findByRole('button', { name: /Claude/ })).toHaveTextContent(
      '12 дек. в 12:05',
    );
    expect(within(region).getByRole('button', { name: /ChatGPT/ })).toHaveTextContent(/^ChatGPT$/);
  });

  it('disconnects an Assistant after asking, and keeps the other', async () => {
    const user = userEvent.setup();
    const fake = connected(claudeToday, chatGptYesterday);
    renderApp(SCREEN);

    const region = await assistantsGroup();
    await user.click(await within(region).findByRole('button', { name: /Claude/ }));
    const sheet = await screen.findByRole('dialog', { name: 'Отключить Claude?' });
    expect(
      within(sheet).getByText('Он сразу потеряет доступ. Подключить снова можно в самом Claude.'),
    ).toBeInTheDocument();
    await user.click(within(sheet).getByRole('button', { name: 'Отключить' }));

    await waitFor(() => {
      expect(within(region).queryByRole('button', { name: /Claude/ })).not.toBeInTheDocument();
    });
    expect(fake.disconnected).toEqual(['CLAUDE']);
    expect(fake.csrf).toEqual(['token-from-server']);
    expect(within(region).getByRole('button', { name: /ChatGPT/ })).toBeInTheDocument();
  });

  it('keeps the Assistant when the question is cancelled', async () => {
    const user = userEvent.setup();
    const fake = connected(claudeToday);
    renderApp(SCREEN);

    const region = await assistantsGroup();
    await user.click(await within(region).findByRole('button', { name: /Claude/ }));
    const sheet = await screen.findByRole('dialog', { name: 'Отключить Claude?' });
    await user.click(within(sheet).getByRole('button', { name: 'Отменить' }));

    await waitFor(() => {
      expect(screen.queryByRole('dialog')).not.toBeInTheDocument();
    });
    expect(fake.disconnected).toEqual([]);
    expect(within(region).getByRole('button', { name: /Claude/ })).toBeInTheDocument();
  });

  it('says so when a disconnect fails, and keeps the row', async () => {
    const user = userEvent.setup();
    connected(claudeToday);
    renderApp(SCREEN);

    const region = await assistantsGroup();
    await user.click(await within(region).findByRole('button', { name: /Claude/ }));
    const sheet = await screen.findByRole('dialog', { name: 'Отключить Claude?' });
    network.goOffline();
    await user.click(within(sheet).getByRole('button', { name: 'Отключить' }));

    expect(await within(region).findByText(NO_CONNECTION)).toBeInTheDocument();
    expect(within(region).getByRole('button', { name: /Claude/ })).toBeInTheDocument();
  });

  it('is online only: without the server it says so, and «Повторить» loads it', async () => {
    const user = userEvent.setup();
    connected(claudeToday);
    // The section's load meets no server (the rest of the app loaded before).
    server.use(http.get('/api/assistants', () => HttpResponse.error(), { once: true }));
    renderApp(SCREEN);

    expect(await screen.findByText(NO_CONNECTION)).toBeInTheDocument();
    expect(screen.queryByText('Адрес')).not.toBeInTheDocument();

    await user.click(screen.getByRole('button', { name: 'Повторить' }));

    const region = await assistantsGroup();
    expect(within(region).getByRole('button', { name: /Claude/ })).toBeInTheDocument();
  });

  it('copies the address', async () => {
    const user = userEvent.setup();
    const writeText = vi.fn<(text: string) => Promise<void>>(() => Promise.resolve());
    vi.spyOn(navigator.clipboard, 'writeText').mockImplementation(writeText);
    renderApp(SCREEN);

    const group = await addressGroup();
    await user.click(within(group).getByRole('button', { name: 'Скопировать' }));

    expect(await within(group).findByText('Адрес скопирован')).toBeInTheDocument();
    expect(writeText).toHaveBeenCalledWith(MCP_ADDRESS);
  });
});
