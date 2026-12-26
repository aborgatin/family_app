import { screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { assistantsServer, type ActionFixture } from '@/test/assistants';
import { anna, boris, invitesHandler, membersHandler, sessionHandler } from '@/test/fixtures';
import { backLink } from '@/test/navBar';
import { network } from '@/test/network';
import { renderApp } from '@/test/renderApp';
import { server } from '@/test/server';

// «Действия ассистентов» (spec #167 "Assistant actions log", "UI and Copy"; ticket #174): what the
// Member's Assistants changed, newest first, each row opening what it changed; its row in Settings
// «Ассистенты» (its own screen since #223) shows once the log has a row.

const LOG = '/settings/assistants/actions';
const TITLE = 'Действия ассистентов';
const EMPTY = 'Ассистенты пока ничего не меняли.';
const NO_CONNECTION = 'Нет связи с сервером. Проверьте интернет и попробуйте ещё раз.';

// 18:20 in Moscow, where every test runs.
const NOW = new Date('2026-12-20T15:20:00Z');
const LIST_ID = '7d1f3c62-0000-4000-8000-000000000001';

function action(at: string, summary: string, extra: Partial<ActionFixture> = {}): ActionFixture {
  return {
    id: crypto.randomUUID(),
    assistant: 'CLAUDE',
    at,
    tool: 'add_items',
    summary,
    url: `https://family.example.com/lists/${LIST_ID}`,
    ...extra,
  };
}

const added = action('2026-12-20T15:20:00Z', 'Добавил 12 товаров в «Mercadona», 2 пропустил');
const created = action('2026-12-19T06:05:00Z', 'Создал список «Дом»', {
  assistant: 'CHATGPT',
  tool: 'create_list',
});

beforeEach(() => {
  vi.useFakeTimers({ toFake: ['Date'], now: NOW });
  server.use(sessionHandler({ bootstrapRequired: false, member: anna }).handler);
  server.use(membersHandler([anna, boris]), invitesHandler([]));
});
afterEach(() => {
  vi.useRealTimers();
});

function logged(...actions: ActionFixture[]) {
  server.use(...assistantsServer([], actions).handlers);
}

describe('«Действия ассистентов» in Settings', () => {
  it('is a row of «Ассистенты» once the log has a row, and opens the log', async () => {
    logged(added);
    renderApp('/settings/assistants');

    const region = await screen.findByRole('region', { name: 'Ассистенты' });
    await userEvent.click(await within(region).findByRole('link', { name: TITLE }));

    expect(await screen.findByRole('heading', { name: TITLE, level: 1 })).toBeInTheDocument();
  });

  it('is not there while the log is empty', async () => {
    renderApp('/settings/assistants');

    await screen.findByText('Адрес');
    expect(screen.queryByRole('link', { name: TITLE })).not.toBeInTheDocument();
  });
});

describe('the log screen', () => {
  it('goes back to «Ассистенты»', async () => {
    logged(added);
    const app = renderApp(LOG);
    await screen.findByRole('link', { name: /Mercadona/ });

    expect(backLink()).toHaveAccessibleName('Подключения');
    await userEvent.click(backLink());

    expect(
      await screen.findByRole('heading', { name: 'Подключения', level: 1 }),
    ).toBeInTheDocument();
    expect(app.location()).toBe('/settings/assistants');
  });

  it('shows each action as «day, time · Assistant · what it did», newest first', async () => {
    logged(added, created);
    renderApp(LOG);

    const rows = await screen.findAllByRole('link', { name: /·/ });
    expect(rows.map((row) => row.textContent)).toEqual([
      'Сегодня, 18:20 · Claude · Добавил 12 товаров в «Mercadona», 2 пропустил',
      'Вчера, 09:05 · ChatGPT · Создал список «Дом»',
    ]);
  });

  it('opens what an action changed', async () => {
    logged(added);
    const { location } = renderApp(LOG);

    await userEvent.click(await screen.findByRole('link', { name: /Mercadona/ }));

    await waitFor(() => {
      expect(location()).toBe(`/lists/${LIST_ID}`);
    });
  });

  it('says so when Assistants have changed nothing yet', async () => {
    renderApp(LOG);

    expect(await screen.findByText(EMPTY)).toBeInTheDocument();
  });

  it('loads the next 50 rows with «Показать ещё»', async () => {
    const many = Array.from({ length: 51 }, (_, i) =>
      action('2026-12-20T15:20:00Z', `Добавил «Товар ${String(50 - i)}» в «Mercadona»`),
    );
    logged(...many);
    renderApp(LOG);

    expect(await screen.findAllByRole('link', { name: /Товар/ })).toHaveLength(50);
    await userEvent.click(screen.getByRole('button', { name: 'Показать ещё' }));

    expect(await screen.findByRole('link', { name: /«Товар 0»/ })).toBeInTheDocument();
    expect(screen.getAllByRole('link', { name: /Товар/ })).toHaveLength(51);
    expect(screen.queryByRole('button', { name: 'Показать ещё' })).not.toBeInTheDocument();
  });

  it('is online only: without the server it says so, and «Повторить» loads it', async () => {
    logged(added);
    network.goOffline();
    renderApp(LOG);

    expect(await screen.findByText(NO_CONNECTION)).toBeInTheDocument();
    network.goOnline();
    await userEvent.click(screen.getByRole('button', { name: 'Повторить' }));

    expect(await screen.findByRole('link', { name: /Mercadona/ })).toBeInTheDocument();
  });
});
