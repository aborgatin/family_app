import { screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { assistantsServer, type ConnectionFixture } from '@/test/assistants';
import {
  anna,
  boris,
  fixtureId,
  invitesHandler,
  membersHandler,
  sessionHandler,
} from '@/test/fixtures';
import { network } from '@/test/network';
import { renderApp } from '@/test/renderApp';
import { server } from '@/test/server';
import { syncServer } from '@/test/syncServer';

// Ideas through an Assistant (spec #189 "UI and Copy", ticket #197): what an Assistant wrote says
// «<Имя> через Claude» on the Idea and its comments, an Idea with an issue link shows «Issue #N»
// under its status, and the sheet «Новая идея» tells a Member with an Assistant connection they
// can add one by voice, else offers to connect one. Anna is the Member on this device.

const DECEMBER_20 = new Date(2026, 11, 20, 12, 0);

let rows = 0;

/** An Idea as the pull sends it: Boris's, «Новая», made yesterday unless `fields` say otherwise. */
function ideaRow(title: string, fields: Record<string, unknown> = {}) {
  rows += 1;
  return {
    id: fixtureId('idea', rows),
    authorId: boris.id,
    title,
    details: null as string | null,
    status: 'new',
    createdAt: '2026-12-19T09:00:00Z',
    lastActivityAt: '2026-12-19T09:00:00Z',
    via: null as string | null,
    issueUrl: null as string | null,
    ...fields,
  };
}

/** A comment as the pull sends it: written today at 10:12 Moscow time. */
function commentRow(ideaId: string, authorId: string, text: string, via: string | null) {
  rows += 1;
  return {
    id: fixtureId('idea_comment', rows),
    ideaId,
    authorId,
    text,
    asksAuthor: false,
    declines: false,
    createdAt: '2026-12-20T07:12:00Z',
    via,
  };
}

const claude: ConnectionFixture = { assistant: 'CLAUDE', lastCall: null, medical: [] };

beforeEach(() => {
  vi.useFakeTimers({ toFake: ['Date'], now: DECEMBER_20 });
  document.cookie = 'XSRF-TOKEN=token-from-server';
  server.use(sessionHandler({ bootstrapRequired: false, member: anna }).handler);
  server.use(membersHandler([anna, boris]), invitesHandler([]));
  syncServer.seed('member', [
    { id: anna.id, displayName: 'Анна', grammaticalGender: 'FEMININE' },
    { id: boris.id, displayName: 'Борис', grammaticalGender: 'MASCULINE' },
  ]);
});
afterEach(() => {
  vi.useRealTimers();
  vi.restoreAllMocks();
  document.cookie = 'XSRF-TOKEN=; expires=Thu, 01 Jan 1970 00:00:00 GMT';
});

/** The comments, top to bottom, each its meta line then its text (the initial is decorative). */
async function comments() {
  return within(await screen.findByRole('region', { name: 'Обсуждение' }))
    .getAllByRole('article')
    .map((comment) => {
      const shown = comment.cloneNode(true) as HTMLElement;
      shown.querySelectorAll('[aria-hidden="true"]').forEach((hidden) => {
        hidden.remove();
      });
      return shown.textContent;
    });
}

describe('An Idea through an Assistant', () => {
  it('says «через Claude» on the Idea and on the comments written through it', async () => {
    const gifts = ideaRow('Подарки', { via: 'Claude' });
    syncServer.seed('idea', [gifts]);
    syncServer.seed('idea_comment', [
      commentRow(gifts.id, boris.id, 'Кому подарки?', 'Claude'),
      commentRow(gifts.id, anna.id, 'Детям', null),
    ]);
    renderApp(`/ideas/${gifts.id}`);

    expect(await screen.findByText('Борис через Claude · вчера')).toBeInTheDocument();
    await waitFor(async () => {
      expect(await comments()).toEqual([
        'Борис через Claude · сегодня 10:12Кому подарки?',
        'Анна · сегодня 10:12Детям',
      ]);
    });
  });

  it('shows «Issue #N» under the status, linking to the issue', async () => {
    const issue = 'https://github.com/example/family/issues/123';
    const gifts = ideaRow('Подарки', { status: 'in_progress', issueUrl: issue });
    syncServer.seed('idea', [gifts]);
    renderApp(`/ideas/${gifts.id}`);

    const link = await within(await screen.findByRole('region', { name: 'Статус' })).findByRole(
      'link',
      { name: 'Issue #123' },
    );
    expect(link).toHaveAttribute('href', issue);
  });

  it('shows «Issue» for a link with no issue number', async () => {
    const page = 'https://example.com/family/plans/gifts';
    const gifts = ideaRow('Подарки', { issueUrl: page });
    syncServer.seed('idea', [gifts]);
    renderApp(`/ideas/${gifts.id}`);

    expect(await screen.findByRole('link', { name: 'Issue' })).toHaveAttribute('href', page);
  });

  it('shows no issue link while the Idea has none', async () => {
    const gifts = ideaRow('Подарки');
    syncServer.seed('idea', [gifts]);
    renderApp(`/ideas/${gifts.id}`);

    const status = await screen.findByRole('region', { name: 'Статус' });
    expect(within(status).queryByRole('link')).not.toBeInTheDocument();
  });
});

describe('«Скопировать ссылку»', () => {
  async function copyLink(user: ReturnType<typeof userEvent.setup>) {
    await user.click(
      within(await screen.findByRole('banner')).getByRole('button', { name: 'Ещё' }),
    );
    await user.click(await screen.findByRole('menuitem', { name: 'Скопировать ссылку' }));
  }

  it("copies the Idea's app link and says so under its status", async () => {
    const gifts = ideaRow('Подарки');
    syncServer.seed('idea', [gifts]);
    const user = userEvent.setup();
    const writeText = vi.fn<(text: string) => Promise<void>>(() => Promise.resolve());
    vi.spyOn(navigator.clipboard, 'writeText').mockImplementation(writeText);
    renderApp(`/ideas/${gifts.id}`);
    await screen.findByRole('heading', { name: 'Подарки' });

    await copyLink(user);

    expect(writeText).toHaveBeenCalledWith(`http://localhost:3000/ideas/${gifts.id}`);
    const status = await screen.findByRole('region', { name: 'Статус' });
    expect(await within(status).findByRole('status')).toHaveTextContent('Ссылка скопирована');
  });

  it('says so when the link could not be copied', async () => {
    const gifts = ideaRow('Подарки');
    syncServer.seed('idea', [gifts]);
    const user = userEvent.setup();
    vi.spyOn(navigator.clipboard, 'writeText').mockRejectedValue(new Error('denied'));
    renderApp(`/ideas/${gifts.id}`);
    await screen.findByRole('heading', { name: 'Подарки' });

    await copyLink(user);

    const status = await screen.findByRole('region', { name: 'Статус' });
    expect(await within(status).findByText('Не удалось скопировать ссылку')).toBeInTheDocument();
  });
});

describe('«Новая идея» and Assistants', () => {
  async function openSheet(user: ReturnType<typeof userEvent.setup>) {
    await user.click(
      within(await screen.findByRole('banner')).getByRole('button', { name: 'Предложить идею' }),
    );
    return screen.findByRole('dialog', { name: 'Новая идея' });
  }

  it('tells a Member with an Assistant connection they can add one by voice', async () => {
    server.use(...assistantsServer([claude]).handlers);
    const user = userEvent.setup();
    renderApp('/ideas');

    const sheet = await openSheet(user);

    expect(
      await within(sheet).findByText(
        'Или голосом в Claude: «Добавь идею в семейное приложение: …» — она появится здесь же.',
      ),
    ).toBeInTheDocument();
    expect(within(sheet).queryByRole('link', { name: 'Подключить ассистента' })).toBeNull();
  });

  it('offers a Member without one to connect an Assistant in Settings «Ассистенты»', async () => {
    const scrolled = vi.spyOn(Element.prototype, 'scrollIntoView');
    const user = userEvent.setup();
    const app = renderApp('/ideas');

    const sheet = await openSheet(user);
    await user.click(await within(sheet).findByRole('link', { name: 'Подключить ассистента' }));

    expect(app.location()).toBe('/settings#assistants');
    const assistants = await screen.findByRole('region', { name: 'Ассистенты' });
    await waitFor(() => {
      expect(scrolled.mock.contexts).toContain(assistants);
    });
    expect(screen.queryByRole('dialog', { name: 'Новая идея' })).not.toBeInTheDocument();
    expect(screen.queryByText(/Или голосом/)).not.toBeInTheDocument();
  });

  it('closes when «Подключить ассистента» is tapped from Settings', async () => {
    const user = userEvent.setup();
    const app = renderApp('/settings');
    await user.click(
      within(await screen.findByRole('region', { name: 'Идеи' })).getByRole('button', {
        name: 'Предложить идею',
      }),
    );
    const sheet = await screen.findByRole('dialog', { name: 'Новая идея' });

    await user.click(await within(sheet).findByRole('link', { name: 'Подключить ассистента' }));

    expect(app.location()).toBe('/settings#assistants');
    await waitFor(() => {
      expect(screen.queryByRole('dialog', { name: 'Новая идея' })).not.toBeInTheDocument();
    });
  });

  it('says neither offline, where it can’t tell', async () => {
    server.use(...assistantsServer([claude]).handlers);
    const user = userEvent.setup();
    renderApp('/ideas');
    await screen.findByRole('banner');

    network.goOffline();
    const sheet = await openSheet(user);

    expect(
      await within(sheet).findByText(
        'Пишите как есть, в двух словах. Детали уточним в обсуждении.',
      ),
    ).toBeInTheDocument();
    expect(within(sheet).queryByText(/Или голосом/)).not.toBeInTheDocument();
    expect(within(sheet).queryByRole('link', { name: 'Подключить ассистента' })).toBeNull();
  });
});
