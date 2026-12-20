import { screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import {
  anna,
  boris,
  fixtureId,
  invitesHandler,
  membersHandler,
  sessionHandler,
} from '@/test/fixtures';
import { goalsProfileRow } from '@/test/goals';
import { upgradeStoreFrom } from '@/test/olderStore';
import { renderApp } from '@/test/renderApp';
import { server } from '@/test/server';
import { reconnect, syncServer } from '@/test/syncServer';

// Ideas «Идеи» (spec #189, ticket #191): the row on Home, the list `/ideas`, the sheet «Новая
// идея» and the Idea's own screen `/ideas/:id`, where its author fixes or deletes it while it is
// «Новая».

const DECEMBER_20 = new Date(2026, 11, 20, 12, 0);
const UUID = /^[0-9a-f]{8}-[0-9a-f]{4}-4[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$/;

let ideas = 0;

/** An Idea as the pull sends it: Anna's, «Новая», made yesterday unless `fields` say otherwise. */
function ideaRow(title: string, fields: Record<string, unknown> = {}) {
  ideas += 1;
  return {
    id: fixtureId('idea', ideas),
    authorId: anna.id,
    title,
    details: null as string | null,
    status: 'new',
    createdAt: '2026-12-19T09:00:00Z',
    lastActivityAt: '2026-12-19T09:00:00Z',
    ...fields,
  };
}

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
  document.cookie = 'XSRF-TOKEN=; expires=Thu, 01 Jan 1970 00:00:00 GMT';
});

async function ideaList() {
  return screen.findByRole('region', { name: 'Идеи' });
}

/** The rows, top to bottom, each its title then its «<Имя> · вчера» (the initial is decorative). */
async function rows() {
  return within(await ideaList())
    .getAllByRole('link')
    .map((row) => {
      const shown = row.cloneNode(true) as HTMLElement;
      shown.querySelectorAll('[aria-hidden="true"]').forEach((hidden) => {
        hidden.remove();
      });
      return shown.textContent;
    });
}

describe('Home', () => {
  it('has a row «Идеи» after «Цели и сферы», with no count, opening the Ideas', async () => {
    syncServer.seed('goals_profile', [goalsProfileRow(true)]);
    syncServer.seed('idea', [ideaRow('Подарки')]);
    const user = userEvent.setup();
    const app = renderApp('/');

    const row = await screen.findByRole('link', { name: 'Идеи' });
    const goals = await screen.findByRole('link', { name: /^Цели и сферы/ });
    expect(goals.compareDocumentPosition(row) & Node.DOCUMENT_POSITION_FOLLOWING).toBeTruthy();

    await user.click(row);
    expect(app.location()).toBe('/ideas');
    expect(await screen.findByRole('heading', { level: 1, name: 'Идеи' })).toBeInTheDocument();
  });
});

describe('The Ideas', () => {
  it('says there are none yet, offering «Предложить идею»', async () => {
    const user = userEvent.setup();
    renderApp('/ideas');

    expect(
      await screen.findByText('Идей пока нет. Что хочется улучшить в приложении?'),
    ).toBeInTheDocument();
    await user.click(
      within(screen.getByRole('main')).getByRole('button', { name: 'Предложить идею' }),
    );
    expect(await screen.findByRole('dialog', { name: 'Новая идея' })).toBeInTheDocument();
  });

  it('lists them newest first, each with its author and day, back to Home', async () => {
    syncServer.seed('idea', [
      ideaRow('Напоминать про лекарства', {
        authorId: boris.id,
        createdAt: '2026-12-17T09:00:00Z',
        lastActivityAt: '2026-12-17T09:00:00Z',
      }),
      ideaRow('Подарки ко дням рождения'),
      ideaRow('Тёмная тема', {
        createdAt: '2026-12-20T08:00:00Z',
        lastActivityAt: '2026-12-20T08:00:00Z',
      }),
    ]);
    const user = userEvent.setup();
    const app = renderApp('/ideas');

    await waitFor(async () => {
      expect(await rows()).toEqual([
        'Тёмная темаАнна · сегодня',
        'Подарки ко дням рожденияАнна · вчера',
        'Напоминать про лекарстваБорис · 3 дня назад',
      ]);
    });
    expect(
      screen.getByText(
        'Идеи видят оба взрослых. О новых идеях узнаёт тот, у кого в Настройках включён «Разработчик». Автору приходит уведомление, когда меняется статус.',
      ),
    ).toBeInTheDocument();
    expect(
      within(screen.getByRole('main')).getByRole('button', { name: 'Предложить идею' }),
    ).toBeInTheDocument();

    await user.click(within(screen.getByRole('banner')).getByRole('link', { name: /Семья/ }));
    expect(app.location()).toBe('/');
  });
});

describe('«Новая идея»', () => {
  async function openSheet(user: ReturnType<typeof userEvent.setup>) {
    await user.click(
      within(await screen.findByRole('banner')).getByRole('button', { name: 'Предложить идею' }),
    );
    return screen.findByRole('dialog', { name: 'Новая идея' });
  }

  it('sends it from «+», «Отправить» waiting for «Коротко»', async () => {
    const user = userEvent.setup();
    const app = renderApp('/ideas');

    const sheet = await openSheet(user);
    expect(within(sheet).getByRole('button', { name: 'Отмена' })).toBeInTheDocument();
    const send = within(sheet).getByRole('button', { name: 'Отправить' });
    expect(send).toBeDisabled();
    expect(
      within(sheet).getByText('Пишите как есть, в двух словах. Детали уточним в обсуждении.'),
    ).toBeInTheDocument();

    await user.type(within(sheet).getByRole('textbox', { name: 'Коротко' }), ' Тёмная тема ');
    await user.type(within(sheet).getByRole('textbox', { name: 'Подробнее' }), 'Вечером слепит');
    expect(send).toBeEnabled();
    await user.click(send);

    await waitFor(() => {
      expect(screen.queryByRole('dialog', { name: 'Новая идея' })).not.toBeInTheDocument();
    });
    expect(app.location()).toBe('/ideas');
    await waitFor(async () => {
      expect(await rows()).toEqual(['Тёмная темаАнна · сегодня']);
    });
    await waitFor(() => {
      expect(syncServer.operations('idea')).toHaveLength(1);
    });
    const [sent] = syncServer.operations('idea');
    expect(sent?.id).toMatch(UUID);
    expect(sent?.op).toBe('upsert');
    expect(sent?.fields).toEqual({
      authorId: anna.id,
      title: 'Тёмная тема',
      details: 'Вечером слепит',
      status: 'new',
    });
  });

  it('drops what was typed on «Отмена»', async () => {
    const user = userEvent.setup();
    renderApp('/ideas');

    const sheet = await openSheet(user);
    await user.type(within(sheet).getByRole('textbox', { name: 'Коротко' }), 'Тёмная тема');
    await user.click(within(sheet).getByRole('button', { name: 'Отмена' }));

    await waitFor(() => {
      expect(screen.queryByRole('dialog', { name: 'Новая идея' })).not.toBeInTheDocument();
    });
    const again = await openSheet(user);
    expect(within(again).getByRole('textbox', { name: 'Коротко' })).toHaveValue('');
    expect(syncServer.operations('idea')).toEqual([]);
  });

  it('sends an Idea made offline once the connection is back', async () => {
    const user = userEvent.setup();
    renderApp('/ideas');
    await screen.findByText('Идей пока нет. Что хочется улучшить в приложении?');
    syncServer.goOffline();

    const sheet = await openSheet(user);
    await user.type(within(sheet).getByRole('textbox', { name: 'Коротко' }), 'Тёмная тема');
    await user.click(within(sheet).getByRole('button', { name: 'Отправить' }));

    await waitFor(async () => {
      expect(await rows()).toEqual(['Тёмная темаАнна · сегодня']);
    });
    expect(syncServer.operations('idea')).toEqual([]);

    reconnect();
    await waitFor(() => {
      expect(syncServer.operations('idea')).toHaveLength(1);
    });
    expect(syncServer.operations('idea')[0]?.fields).toEqual({
      authorId: anna.id,
      title: 'Тёмная тема',
      status: 'new',
    });
  });
});

describe('An Idea', () => {
  it('opens from its row: its title, author and day, and its details', async () => {
    const gifts = ideaRow('Подарки ко дням рождения', { details: 'Чтобы не забыть' });
    syncServer.seed('idea', [gifts]);
    const user = userEvent.setup();
    const app = renderApp('/ideas');

    await user.click(await within(await ideaList()).findByRole('link', { name: /Подарки/ }));

    expect(app.location()).toBe(`/ideas/${gifts.id}`);
    expect(
      await screen.findByRole('heading', { level: 1, name: 'Подарки ко дням рождения' }),
    ).toBeInTheDocument();
    expect(screen.getByText('Анна · вчера')).toBeInTheDocument();
    await user.click(within(screen.getByRole('banner')).getByRole('link', { name: /Идеи/ }));
    expect(app.location()).toBe('/ideas');
  });

  it('lets its author fix the title and details in place while it is «Новая»', async () => {
    const gifts = ideaRow('Подарки', { details: 'Чтобы не забыть' });
    syncServer.seed('idea', [gifts]);
    const user = userEvent.setup();
    renderApp(`/ideas/${gifts.id}`);

    const title = await screen.findByRole('textbox', { name: 'Коротко' });
    await user.clear(title);
    await user.type(title, 'Подарки детям{Enter}');
    const details = screen.getByRole('textbox', { name: 'Подробнее' });
    await user.click(details);
    await user.type(details, ' заранее');
    await user.tab();

    expect(
      await screen.findByRole('heading', { level: 1, name: 'Подарки детям' }),
    ).toBeInTheDocument();
    await waitFor(() => {
      expect(syncServer.row('idea', gifts.id)).toMatchObject({
        title: 'Подарки детям',
        details: 'Чтобы не забыть заранее',
      });
    });
    expect(syncServer.operations('idea').map((op) => op.fields)).toEqual([
      { title: 'Подарки детям' },
      { details: 'Чтобы не забыть заранее' },
    ]);
  });

  it('lets its author delete it while it is «Новая», after asking', async () => {
    const gifts = ideaRow('Подарки');
    syncServer.seed('idea', [gifts]);
    const user = userEvent.setup();
    const app = renderApp(`/ideas/${gifts.id}`);

    await user.click(await screen.findByRole('button', { name: 'Удалить идею' }));
    const sheet = await screen.findByRole('dialog', {
      name: 'Удалить идею „Подарки“ вместе с обсуждением?',
    });
    await user.click(within(sheet).getByRole('button', { name: 'Удалить' }));

    await waitFor(() => {
      expect(app.location()).toBe('/ideas');
    });
    expect(
      await screen.findByText('Идей пока нет. Что хочется улучшить в приложении?'),
    ).toBeInTheDocument();
    await waitFor(() => {
      expect(syncServer.operations('idea')).toEqual([
        expect.objectContaining({ id: gifts.id, op: 'delete' }),
      ]);
    });
  });

  it('shows another Member’s Idea as text only', async () => {
    const lights = ideaRow('Тёмная тема', { authorId: boris.id, details: 'Вечером слепит' });
    syncServer.seed('idea', [lights]);
    renderApp(`/ideas/${lights.id}`);

    expect(
      await screen.findByRole('heading', { level: 1, name: 'Тёмная тема' }),
    ).toBeInTheDocument();
    expect(screen.getByText('Борис · вчера')).toBeInTheDocument();
    const details = screen.getByRole('textbox', { name: 'Подробнее' });
    expect(details).toHaveValue('Вечером слепит');
    expect(details).toHaveAttribute('readonly');
    expect(screen.queryByRole('textbox', { name: 'Коротко' })).not.toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Удалить идею' })).not.toBeInTheDocument();
  });

  it('is text only for its author too once it is no longer «Новая»', async () => {
    const gifts = ideaRow('Подарки', { status: 'discussing', details: 'Чтобы не забыть' });
    syncServer.seed('idea', [gifts]);
    renderApp(`/ideas/${gifts.id}`);

    const details = await screen.findByRole('textbox', { name: 'Подробнее' });
    expect(details).toHaveValue('Чтобы не забыть');
    expect(details).toHaveAttribute('readonly');
    expect(screen.queryByRole('textbox', { name: 'Коротко' })).not.toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Удалить идею' })).not.toBeInTheDocument();
  });

  it('says why a change was refused', async () => {
    const gifts = ideaRow('Подарки');
    syncServer.seed('idea', [gifts]);
    syncServer.rejectWhen(() => ({ code: 'idea.not_new' }));
    const user = userEvent.setup();
    renderApp(`/ideas/${gifts.id}`);

    const title = await screen.findByRole('textbox', { name: 'Коротко' });
    await user.type(title, ' детям{Enter}');

    expect(
      await screen.findByText(
        'Не удалось сохранить: идею уже обсуждают, менять её можно, только пока она новая',
      ),
    ).toBeInTheDocument();
  });
});

describe('The local store', () => {
  it('upgrades from before Ideas, still sending what was waiting', async () => {
    await upgradeStoreFrom(16, async (older) => {
      await older.table('outbox').add({
        table: 'member',
        id: anna.id,
        op: 'upsert',
        fields: { displayName: 'Анна' },
      });
    });
    syncServer.seed('idea', [ideaRow('Подарки')]);

    renderApp('/ideas');

    await waitFor(async () => {
      expect(await rows()).toEqual(['ПодаркиАнна · вчера']);
    });
    await waitFor(() => {
      expect(syncServer.operations('member')).toHaveLength(1);
    });
  });
});
