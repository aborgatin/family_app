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
import { FakeEventSource } from '@/test/eventSource';
import { upgradeStoreFrom } from '@/test/olderStore';
import { renderApp } from '@/test/renderApp';
import { server } from '@/test/server';
import { reconnect, syncServer } from '@/test/syncServer';

// An Idea's Discussion «Обсуждение» (spec #189, ticket #192): Members comment on the Idea's
// screen, another Member asks a Question to the author, which shows «Ждёт ответа» until the author
// writes back, and declining asks why and sends the reason as a comment. The list counts the
// comments and shows «Ждёт ответа» too. Anna is the Member on this device.

const DECEMBER_20 = new Date(2026, 11, 20, 12, 0);

let rows = 0;

/** An Idea as the pull sends it: Anna's, «Новая», made yesterday unless `fields` say otherwise. */
function ideaRow(title: string, fields: Record<string, unknown> = {}) {
  rows += 1;
  return {
    id: fixtureId('idea', rows),
    authorId: anna.id,
    title,
    details: null as string | null,
    status: 'new',
    createdAt: '2026-12-19T09:00:00Z',
    lastActivityAt: '2026-12-19T09:00:00Z',
    ...fields,
  };
}

/** A comment as the pull sends it: written today at 10:12 Moscow time unless `fields` say otherwise. */
function commentRow(
  ideaId: string,
  authorId: string,
  text: string,
  fields: Record<string, unknown> = {},
) {
  rows += 1;
  return {
    id: fixtureId('idea_comment', rows),
    ideaId,
    authorId,
    text,
    asksAuthor: false,
    declines: false,
    createdAt: '2026-12-20T07:12:00Z',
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

/** Opens the live-update connection, so a change the other Member made can be announced. */
async function liveUpdates() {
  await waitFor(() => {
    expect(FakeEventSource.instances).not.toHaveLength(0);
  });
  const sse = FakeEventSource.latest();
  sse.open();
  return () => {
    sse.emit('changed', JSON.stringify({ version: syncServer.latestVersion }));
  };
}

async function discussion() {
  return screen.findByRole('region', { name: 'Обсуждение' });
}

/** The comments, top to bottom, each its meta line then its text (the initial is decorative). */
async function comments() {
  return within(await discussion())
    .getAllByRole('article')
    .map((comment) => {
      const shown = comment.cloneNode(true) as HTMLElement;
      shown.querySelectorAll('[aria-hidden="true"]').forEach((hidden) => {
        hidden.remove();
      });
      return shown.textContent;
    });
}

async function write(user: ReturnType<typeof userEvent.setup>, text: string) {
  await user.type(await screen.findByRole('textbox', { name: 'Комментарий' }), text);
  await user.click(screen.getByRole('button', { name: 'Отправить' }));
}

describe('The Discussion', () => {
  it('shows the comments oldest first, each with its writer and time, under a footer', async () => {
    const gifts = ideaRow('Подарки');
    syncServer.seed('idea', [gifts]);
    syncServer.seed('idea_comment', [
      commentRow(gifts.id, anna.id, 'Сама отвечу', { createdAt: '2026-12-20T07:13:00Z' }),
      commentRow(gifts.id, boris.id, 'Давай обсудим', { createdAt: '2026-12-19T15:40:00Z' }),
      commentRow(ideaRow('Другая').id, boris.id, 'Не сюда'),
    ]);
    renderApp(`/ideas/${gifts.id}`);

    await waitFor(async () => {
      expect(await comments()).toEqual([
        'Борис · вчера 18:40Давай обсудим',
        'Анна · сегодня 10:13Сама отвечу',
      ]);
    });
    expect(
      screen.getByText(
        'Пишут оба взрослых и Claude от имени подключившего. Вопрос к автору приходит ему уведомлением.',
      ),
    ).toBeInTheDocument();
  });

  it('sends a comment, which shows at once', async () => {
    const gifts = ideaRow('Подарки');
    syncServer.seed('idea', [gifts]);
    const user = userEvent.setup();
    renderApp(`/ideas/${gifts.id}`);

    await write(user, ' Давай обсудим ');

    await waitFor(async () => {
      expect(await comments()).toEqual(['Анна · сегодня 12:00Давай обсудим']);
    });
    expect(screen.getByRole('textbox', { name: 'Комментарий' })).toHaveValue('');
    await waitFor(() => {
      expect(syncServer.operations('idea_comment')).toEqual([
        expect.objectContaining({
          op: 'upsert',
          fields: {
            ideaId: gifts.id,
            authorId: anna.id,
            text: 'Давай обсудим',
            asksAuthor: false,
            declines: false,
          },
        }),
      ]);
    });
  });

  it('sends nothing while the field is blank', async () => {
    const gifts = ideaRow('Подарки');
    syncServer.seed('idea', [gifts]);
    const user = userEvent.setup();
    renderApp(`/ideas/${gifts.id}`);

    await user.type(await screen.findByRole('textbox', { name: 'Комментарий' }), '   ');

    expect(screen.getByRole('button', { name: 'Отправить' })).toBeDisabled();
  });

  it('sends a comment written offline once the connection is back', async () => {
    const gifts = ideaRow('Подарки');
    syncServer.seed('idea', [gifts]);
    const user = userEvent.setup();
    renderApp(`/ideas/${gifts.id}`);
    await discussion();
    syncServer.goOffline();

    await write(user, 'Без сети');

    await waitFor(async () => {
      expect(await comments()).toEqual(['Анна · сегодня 12:00Без сети']);
    });
    expect(syncServer.operations('idea_comment')).toEqual([]);
    reconnect();
    await waitFor(() => {
      expect(syncServer.operations('idea_comment')).toHaveLength(1);
    });
  });

  it('offers «Вопрос к автору» to another Member, sending a question', async () => {
    const lights = ideaRow('Тёмная тема', { authorId: boris.id });
    syncServer.seed('idea', [lights]);
    const user = userEvent.setup();
    renderApp(`/ideas/${lights.id}`);

    const chip = await screen.findByRole('button', { name: 'Вопрос к автору' });
    expect(chip).toHaveAttribute('aria-pressed', 'false');
    await user.click(chip);
    expect(chip).toHaveAttribute('aria-pressed', 'true');
    await write(user, 'Для всех экранов?');

    await waitFor(() => {
      expect(syncServer.operations('idea_comment')[0]?.fields).toMatchObject({
        text: 'Для всех экранов?',
        asksAuthor: true,
      });
    });
    expect(await screen.findByRole('button', { name: 'Вопрос к автору' })).toHaveAttribute(
      'aria-pressed',
      'false',
    );
  });

  it('does not offer «Вопрос к автору» to the author', async () => {
    const gifts = ideaRow('Подарки');
    syncServer.seed('idea', [gifts]);
    renderApp(`/ideas/${gifts.id}`);

    await screen.findByRole('textbox', { name: 'Комментарий' });
    expect(screen.queryByRole('button', { name: 'Вопрос к автору' })).not.toBeInTheDocument();
  });

  it('marks a question «Ждёт ответа» until the author writes back', async () => {
    const gifts = ideaRow('Подарки');
    syncServer.seed('idea', [gifts]);
    syncServer.seed('idea_comment', [
      commentRow(gifts.id, boris.id, 'Кому подарки?', { asksAuthor: true }),
    ]);
    const user = userEvent.setup();
    renderApp(`/ideas/${gifts.id}`);

    await waitFor(async () => {
      expect(await comments()).toEqual(['Борис · сегодня 10:12Ждёт ответаКому подарки?']);
    });

    await write(user, 'Детям');

    await waitFor(async () => {
      expect(await comments()).toEqual([
        'Борис · сегодня 10:12Кому подарки?',
        'Анна · сегодня 12:00Детям',
      ]);
    });
  });

  it('follows the other Member’s comment', async () => {
    const gifts = ideaRow('Подарки');
    syncServer.seed('idea', [gifts]);
    renderApp(`/ideas/${gifts.id}`);
    await discussion();
    const announce = await liveUpdates();

    syncServer.seed('idea_comment', [commentRow(gifts.id, boris.id, 'Хорошая идея')]);
    announce();

    await waitFor(async () => {
      expect(await comments()).toEqual(['Борис · сегодня 10:12Хорошая идея']);
    });
  });
});

describe('Declining', () => {
  it('asks why, then sends only the reason as a comment and shows «Не будем»', async () => {
    const lights = ideaRow('Тёмная тема', { authorId: boris.id, status: 'discussing' });
    syncServer.seed('idea', [lights]);
    const user = userEvent.setup();
    renderApp(`/ideas/${lights.id}`);

    const steps = await screen.findByRole('group', { name: 'Статус' });
    await user.click(within(steps).getByRole('button', { name: 'Готово' }));
    await user.click(
      within(await screen.findByRole('dialog', { name: 'Перевести в «Готово»?' })).getByRole(
        'button',
        { name: 'Не будем' },
      ),
    );
    const sheet = await screen.findByRole('dialog', { name: 'Почему не будем?' });
    const done = within(sheet).getByRole('button', { name: 'Готово' });
    expect(done).toBeDisabled();
    await user.type(within(sheet).getByRole('textbox'), 'Уже есть в Настройках');
    await user.click(done);

    await waitFor(() => {
      expect(within(steps).getByRole('button', { name: 'Не будем' })).toHaveAttribute(
        'aria-current',
        'step',
      );
    });
    expect(syncServer.operations('idea_comment')).toEqual([
      expect.objectContaining({
        fields: {
          ideaId: lights.id,
          authorId: anna.id,
          text: 'Уже есть в Настройках',
          asksAuthor: false,
          declines: true,
        },
      }),
    ]);
    expect(syncServer.operations('idea')).toEqual([]);
    await waitFor(async () => {
      expect(await comments()).toEqual(['Анна · сегодня 12:00Уже есть в Настройках']);
    });
  });

  it('keeps the Idea on «Отмена»', async () => {
    const gifts = ideaRow('Подарки');
    syncServer.seed('idea', [gifts]);
    const user = userEvent.setup();
    renderApp(`/ideas/${gifts.id}`);

    const steps = await screen.findByRole('group', { name: 'Статус' });
    await user.click(within(steps).getByRole('button', { name: 'Готово' }));
    await user.click(
      within(await screen.findByRole('dialog', { name: 'Перевести в «Готово»?' })).getByRole(
        'button',
        { name: 'Не будем' },
      ),
    );
    const sheet = await screen.findByRole('dialog', { name: 'Почему не будем?' });
    await user.type(within(sheet).getByRole('textbox'), 'Передумала');
    await user.click(within(sheet).getByRole('button', { name: 'Отмена' }));

    await waitFor(() => {
      expect(screen.queryByRole('dialog')).not.toBeInTheDocument();
    });
    expect(syncServer.operations('idea_comment')).toEqual([]);
    expect(within(steps).getByRole('button', { name: 'Новая' })).toHaveAttribute(
      'aria-current',
      'step',
    );
  });
});

describe('The list', () => {
  it('counts each Idea’s comments and shows «Ждёт ответа»', async () => {
    const one = ideaRow('Одна');
    const two = ideaRow('Две');
    const five = ideaRow('Пять');
    const none = ideaRow('Без комментариев');
    const asked = ideaRow('С вопросом');
    syncServer.seed('idea', [one, two, five, none, asked]);
    syncServer.seed('idea_comment', [
      commentRow(one.id, boris.id, '1'),
      ...[1, 2].map((n) => commentRow(two.id, boris.id, String(n))),
      ...[1, 2, 3, 4, 5].map((n) => commentRow(five.id, anna.id, String(n))),
      commentRow(asked.id, boris.id, 'Кому?', { asksAuthor: true }),
    ]);
    renderApp('/ideas');

    const list = await screen.findByRole('region', { name: 'Идеи' });
    const row = (title: string) => within(list).findByRole('link', { name: new RegExp(title) });
    // The rows come before the comments and the Members: wait for what each row shows.
    await waitFor(async () => {
      expect(await row('Одна')).toHaveTextContent('Анна · вчера · 1 комментарий');
    });
    await waitFor(async () => {
      expect(await row('Две')).toHaveTextContent('Анна · вчера · 2 комментария');
    });
    await waitFor(async () => {
      expect(await row('Пять')).toHaveTextContent('Анна · вчера · 5 комментариев');
    });
    await waitFor(async () => {
      expect(await row('С вопросом')).toHaveTextContent('Ждёт ответа');
    });
    expect(await row('Без комментариев')).toHaveTextContent(/Анна · вчера$/);
    expect(await row('Одна')).not.toHaveTextContent('Ждёт ответа');
  });
});

describe('The local store', () => {
  it('upgrades from before Discussions, still sending what was waiting', async () => {
    const gifts = ideaRow('Подарки');
    await upgradeStoreFrom(17, async (older) => {
      await older.table('outbox').add({
        table: 'idea',
        id: gifts.id,
        op: 'upsert',
        fields: { status: 'discussing' },
      });
    });
    syncServer.seed('idea', [gifts]);
    syncServer.seed('idea_comment', [commentRow(gifts.id, boris.id, 'Давай обсудим')]);

    renderApp(`/ideas/${gifts.id}`);

    await waitFor(async () => {
      expect(await comments()).toEqual(['Борис · сегодня 10:12Давай обсудим']);
    });
    await waitFor(() => {
      expect(syncServer.operations('idea')).toHaveLength(1);
    });
  });
});
