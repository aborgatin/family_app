import { screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { http, HttpResponse } from 'msw';
import { afterEach, beforeEach, describe, expect, it } from 'vitest';
import { assistantsServer } from '@/test/assistants';
import { anna, boris, invitesHandler, membersHandler, sessionHandler } from '@/test/fixtures';
import { backLink } from '@/test/navBar';
import { network } from '@/test/network';
import { renderApp } from '@/test/renderApp';
import { server } from '@/test/server';

// Settings «Настройки» as a short table of contents (spec #222, ticket #223): a profile card, then
// «Уведомления», «Оформление», «Подключения», «Общее для семьи» and «Что нового», each opening its
// screen.

/**
 * The rows of Settings that open a screen, top to bottom, each named by its title then its value
 * or subtitle («Уведомления Выкл.»).
 */
function rowLinks(): HTMLElement[] {
  return within(screen.getByRole('main')).getAllByRole('link');
}

/** Answers `GET /api/assistants` with `answer`, and tells when it has. */
function assistantsAnswer(answer: () => Response) {
  let answered = false;
  server.use(
    http.get('/api/assistants', () => {
      answered = true;
      return answer();
    }),
  );
  return {
    async waitForIt() {
      await waitFor(() => {
        expect(answered).toBe(true);
      });
      // Let the screen take the answer in.
      await new Promise((resolve) => setTimeout(resolve, 0));
    },
  };
}

describe('Settings', () => {
  beforeEach(() => {
    server.use(sessionHandler({ bootstrapRequired: false, member: anna }).handler);
    server.use(membersHandler([anna, boris]), invitesHandler([]));
  });

  it('opens from the home screen', async () => {
    const user = userEvent.setup();

    const app = renderApp('/');
    await user.click(await screen.findByRole('link', { name: 'Настройки' }));

    expect(await screen.findByRole('heading', { name: 'Настройки', level: 1 })).toBeInTheDocument();
    expect(app.location()).toBe('/settings');
  });

  it('is a short table of contents, in order', async () => {
    renderApp('/settings');

    await screen.findByRole('link', { name: /Анна/ });
    const links = rowLinks();
    expect(links).toHaveLength(7);
    [
      /^Анна/,
      /^Уведомления/,
      /^Оформление$/,
      /^Подключения/,
      /^Взрослые и дети$/,
      /^Лекарства$/,
      /^Что нового$/,
    ].forEach((name, index) => {
      expect(links[index]).toHaveAccessibleName(name);
    });
    const shared = screen.getByRole('region', { name: 'Общее для семьи' });
    expect(within(shared).getAllByRole('link')).toEqual([links[4], links[5]]);
    expect(screen.getByRole('link', { name: /Анна/ })).toHaveTextContent('Имя, пароль, выход');
    for (const gone of ['Цели и сферы', 'Идеи', 'Предложить идею', 'Выйти']) {
      expect(screen.queryByText(gone)).not.toBeInTheDocument();
    }
  });

  it.each([
    [/Анна/, '/settings/profile', 'Профиль'],
    [/^Уведомления/, '/settings/notifications', 'Уведомления'],
    ['Оформление', '/settings/appearance', 'Оформление'],
    ['Подключения', '/settings/assistants', 'Подключения'],
    ['Взрослые и дети', '/settings/family', 'Взрослые и дети'],
    ['Лекарства', '/settings/medicines', 'Лекарства'],
  ])('«%s» opens its screen, which goes back to «Настройки»', async (row, path, title) => {
    const user = userEvent.setup();
    const app = renderApp('/settings');

    await user.click(await screen.findByRole('link', { name: row }));

    expect(await screen.findByRole('heading', { level: 1, name: title })).toBeInTheDocument();
    expect(app.location()).toBe(path);
    await user.click(backLink());
    expect(await screen.findByRole('heading', { level: 1, name: 'Настройки' })).toBeInTheDocument();
  });

  it('«Что нового» is the last row and opens the Announcement list', async () => {
    const user = userEvent.setup();
    const app = renderApp('/settings');

    await user.click(await screen.findByRole('link', { name: 'Что нового' }));

    expect(app.location()).toBe('/whats-new');
  });

  it('shows the Notifications switch as «Выкл.»', async () => {
    renderApp('/settings');

    expect(await screen.findByRole('link', { name: /Уведомления/ })).toHaveTextContent('Выкл.');
  });

  it('shows the Notifications switch as «Вкл.», after a restart with no connection too', async () => {
    server.use(
      sessionHandler({
        bootstrapRequired: false,
        member: { ...anna, notificationsEnabled: true },
      }).handler,
    );
    const first = renderApp('/settings');
    expect(await screen.findByRole('link', { name: /Уведомления/ })).toHaveTextContent('Вкл.');
    first.unmount();

    network.goOffline();
    renderApp('/settings');

    expect(await screen.findByRole('link', { name: /Уведомления/ })).toHaveTextContent('Вкл.');
  });

  it('names the connected Assistants', async () => {
    server.use(
      ...assistantsServer([
        { assistant: 'CLAUDE', lastCall: null, medical: [] },
        { assistant: 'CHATGPT', lastCall: null, medical: [] },
      ]).handlers,
    );
    renderApp('/settings');

    await waitFor(() => {
      expect(screen.getByRole('link', { name: /Подключения/ })).toHaveAccessibleName(
        /^Подключения\s*Claude, ChatGPT$/,
      );
    });
  });

  it('shows no value for the Assistants with none connected', async () => {
    const assistants = assistantsAnswer(() =>
      HttpResponse.json({
        address: 'https://family.example.com/mcp',
        connections: [],
        hasActions: false,
      }),
    );
    renderApp('/settings');

    await assistants.waitForIt();
    expect(await screen.findByRole('link', { name: /Подключения/ })).toHaveAccessibleName(
      'Подключения',
    );
  });

  it("shows no value and no error for the Assistants when they can't be loaded", async () => {
    const assistants = assistantsAnswer(() => HttpResponse.error());
    renderApp('/settings');

    await assistants.waitForIt();
    expect(await screen.findByRole('link', { name: /Подключения/ })).toHaveAccessibleName(
      'Подключения',
    );
    // The app-wide offline indicator may say so; Settings itself shows no failure.
    expect(screen.queryByRole('button', { name: 'Повторить' })).not.toBeInTheDocument();
  });

  it('leads back to the home screen', async () => {
    const user = userEvent.setup();

    const app = renderApp('/settings');
    await user.click(await screen.findByRole('link', { name: 'Семья' }));

    expect(await screen.findByRole('region', { name: 'Закреплённые' })).toBeInTheDocument();
    expect(app.location()).toBe('/');
  });
});

describe('«Тема»', () => {
  beforeEach(() => {
    localStorage.clear();
    server.use(sessionHandler({ bootstrapRequired: false, member: anna }).handler);
    server.use(membersHandler([anna, boris]), invitesHandler([]));
  });
  afterEach(() => {
    localStorage.clear();
  });

  async function themeChoice() {
    return screen.findByRole('combobox', { name: 'Тема' });
  }

  /** The `storage` events the theme script in index.html listens to. */
  function storageEvents() {
    const keys: (string | null)[] = [];
    const listener = (event: StorageEvent) => {
      keys.push(event.key);
    };
    window.addEventListener('storage', listener);
    const stop = () => {
      window.removeEventListener('storage', listener);
    };
    return { keys, stop };
  }

  it('starts at «Авто» on a device without a choice', async () => {
    renderApp('/settings/appearance');

    const choice = await themeChoice();
    expect(choice).toHaveDisplayValue('Авто');
    expect(
      within(choice)
        .getAllByRole('option')
        .map((option) => option.textContent),
    ).toEqual(['Авто', 'Светлая', 'Тёмная']);
  });

  it('starts at the choice stored on this device', async () => {
    localStorage.setItem('theme', 'light');

    renderApp('/settings/appearance');

    expect(await themeChoice()).toHaveDisplayValue('Светлая');
  });

  it('stores «Тёмная» on this device and applies it at once', async () => {
    const events = storageEvents();
    const user = userEvent.setup();

    renderApp('/settings/appearance');
    await user.selectOptions(await themeChoice(), 'Тёмная');
    events.stop();

    expect(localStorage.getItem('theme')).toBe('dark');
    expect(events.keys).toEqual(['theme']);
    expect(await themeChoice()).toHaveDisplayValue('Тёмная');
  });

  it('forgets the choice for «Авто», so the system theme applies again', async () => {
    localStorage.setItem('theme', 'dark');
    const events = storageEvents();
    const user = userEvent.setup();

    renderApp('/settings/appearance');
    await user.selectOptions(await themeChoice(), 'Авто');
    events.stop();

    expect(localStorage.getItem('theme')).toBeNull();
    expect(events.keys).toEqual(['theme']);
  });
});

describe('«Оформление»', () => {
  beforeEach(() => {
    server.use(sessionHandler({ bootstrapRequired: false, member: anna }).handler);
  });

  it('opens «Главный экран», which goes back to it', async () => {
    const user = userEvent.setup();
    const app = renderApp('/settings/appearance');

    await user.click(await screen.findByRole('link', { name: 'Главный экран' }));
    expect(app.location()).toBe('/settings/modules');
    await user.click(backLink());

    expect(app.location()).toBe('/settings/appearance');
  });
});
