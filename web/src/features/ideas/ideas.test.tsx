import { screen, waitFor, within } from '@testing-library/react';
import userEvent, { type UserEvent } from '@testing-library/user-event';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import {
  UUID_V4,
  anna,
  boris,
  invitesHandler,
  listRow,
  membersHandler,
  moduleChoiceRow,
  pinRow,
  sessionHandler,
} from '@/test/fixtures';
import { FakeEventSource } from '@/test/eventSource';
import { commentRow, ideaRow } from '@/test/ideas';
import { upgradeStoreFrom } from '@/test/olderStore';
import { moduleLabels, moduleTile } from '@/test/home';
import { renderApp } from '@/test/renderApp';
import { server } from '@/test/server';
import { reconnect, syncServer } from '@/test/syncServer';

// Ideas «Идеи» (spec #189, tickets #191 and #194; the tile on Home, spec #208): the list `/ideas` split by
// status, the sheet «Новая идея» and the Idea's own screen `/ideas/:id`, where any Member moves
// its status step by step and its author fixes or deletes it while it is «Новая».

const DECEMBER_20 = new Date(2026, 11, 20, 12, 0);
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

describe('The «Идеи» tile on Home', () => {
  it('opens the Ideas, with no count while none of this Member’s Ideas awaits their answer', async () => {
    const gifts = ideaRow('Подарки');
    const borisIdea = ideaRow('Тёмная тема', { authorId: boris.id });
    const answered = ideaRow('Фото');
    syncServer.seed('idea', [gifts, borisIdea, answered]);
    syncServer.seed('idea_comment', [
      // Anna asks Boris about his Idea: it awaits Boris, not her.
      commentRow(borisIdea.id, anna.id, 'Как именно?', { asksAuthor: true }),
      commentRow(answered.id, boris.id, 'Как именно?', { asksAuthor: true }),
      commentRow(answered.id, anna.id, 'Как именно?', { createdAt: '2026-12-20T08:00:00Z' }),
    ]);
    syncServer.seed('list', [listRow(1, 'Дом', 'TODO')]);
    syncServer.seed('pin', [pinRow(1, listRow(1, 'Дом', 'TODO').id)]);
    const user = userEvent.setup();
    const app = renderApp('/');
    // The first pull has come: its pinned List is on Home.
    await screen.findByRole('link', { name: /Дом/ });

    const ideas = await moduleTile(/^Идеи/);
    expect(ideas).toHaveAccessibleName('Идеи');
    expect(ideas).toHaveTextContent(/^Идеи$/);

    await user.click(ideas);
    expect(app.location()).toBe('/ideas');
    expect(await screen.findByRole('heading', { level: 1, name: 'Идеи' })).toBeInTheDocument();
  });

  it('counts this Member’s Ideas awaiting their answer', async () => {
    const gifts = ideaRow('Подарки');
    const photos = ideaRow('Фото');
    const theme = ideaRow('Тёмная тема');
    syncServer.seed('idea', [gifts, photos, theme]);
    syncServer.seed('idea_comment', [
      commentRow(gifts.id, boris.id, 'Как именно?', { asksAuthor: true }),
      commentRow(photos.id, boris.id, 'Как именно?', { asksAuthor: true }),
      // Boris's plain comment asks nothing.
      commentRow(theme.id, boris.id, 'Как именно?'),
    ]);

    renderApp('/');

    const ideas = await moduleTile('Идеи, ждут вашего ответа: 2');
    expect(ideas).toHaveTextContent(/^Идеи2ждут вашего ответа: 2$/);
  });

  it('counts them on the tile the Member moved first too', async () => {
    const gifts = ideaRow('Подарки');
    syncServer.seed('idea', [gifts]);
    syncServer.seed('idea_comment', [
      commentRow(gifts.id, boris.id, 'Как именно?', { asksAuthor: true }),
    ]);
    syncServer.seed('module_choice', [moduleChoiceRow('ideas', { shown: true, position: 1 })]);

    renderApp('/');

    await moduleTile('Идеи, ждут вашего ответа: 1');
    await waitFor(async () => {
      expect((await moduleLabels())[0]).toMatch(/^Идеи1/);
    });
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
        'Идеи видят оба взрослых. О новых идеях узнаёт тот, у кого включены уведомления «Новые идеи». Автору приходит уведомление, когда меняется статус.',
      ),
    ).toBeInTheDocument();
    expect(
      within(screen.getByRole('main')).getByRole('button', { name: 'Предложить идею' }),
    ).toBeInTheDocument();

    await user.click(within(screen.getByRole('banner')).getByRole('link', { name: /Семья/ }));
    expect(app.location()).toBe('/');
  });

  it('splits them into «Новые», «В работе» and «Закрытые», newest activity first', async () => {
    syncServer.seed('idea', [
      ideaRow('Тёмная тема'),
      ideaRow('Подарки ко дням рождения', {
        status: 'discussing',
        lastActivityAt: '2026-12-19T10:00:00Z',
      }),
      ideaRow('Напоминать про лекарства', {
        authorId: boris.id,
        status: 'in_progress',
        lastActivityAt: '2026-12-20T08:00:00Z',
      }),
      ideaRow('Виджет погоды', { status: 'done', lastActivityAt: '2026-12-18T10:00:00Z' }),
      ideaRow('Чат', { status: 'declined', lastActivityAt: '2026-12-19T10:00:00Z' }),
    ]);
    const user = userEvent.setup();
    renderApp('/ideas');

    const fresh = await screen.findByRole('radio', { name: 'Новые · 1' });
    expect(fresh).toBeChecked();
    await waitFor(async () => {
      expect(await rows()).toEqual(['Тёмная темаАнна · вчера']);
    });

    await user.click(screen.getByRole('radio', { name: 'В работе · 2' }));
    expect(await rows()).toEqual([
      'Напоминать про лекарстваБорис · вчера',
      'Подарки ко дням рожденияАнна · вчераОбсуждаем',
    ]);

    await user.click(screen.getByRole('radio', { name: 'Закрытые' }));
    expect(await rows()).toEqual(['ЧатАнна · вчераНе будем', 'Виджет погодыАнна · вчера']);
  });

  const FOOTER =
    'Идеи видят оба взрослых. О новых идеях узнаёт тот, у кого включены уведомления «Новые идеи». Автору приходит уведомление, когда меняется статус.';

  it('says who sees them and who is told also with none yet', async () => {
    renderApp('/ideas');

    await screen.findByText('Идей пока нет. Что хочется улучшить в приложении?');
    expect(screen.getByText(FOOTER)).toBeInTheDocument();
  });

  it('says who sees them and who is told also on an empty segment', async () => {
    syncServer.seed('idea', [ideaRow('Чат', { status: 'declined' })]);
    renderApp('/ideas');

    expect(await screen.findByText('Новых идей нет')).toBeInTheDocument();
    expect(screen.getByText(FOOTER)).toBeInTheDocument();
  });

  it('says when a segment is empty', async () => {
    syncServer.seed('idea', [ideaRow('Чат', { status: 'declined' })]);
    const user = userEvent.setup();
    renderApp('/ideas');

    expect(await screen.findByText('Новых идей нет')).toBeInTheDocument();
    expect(screen.getByRole('radio', { name: 'Новые · 0' })).toBeChecked();
    await user.click(screen.getByRole('radio', { name: 'В работе · 0' }));
    expect(await screen.findByText('В работе ничего нет')).toBeInTheDocument();
    await user.click(screen.getByRole('radio', { name: 'Закрытые' }));
    expect(await rows()).toEqual(['ЧатАнна · вчераНе будем']);
  });

  it('says «Закрытых пока нет» with nothing closed, and opens on «Новые» each time', async () => {
    syncServer.seed('idea', [ideaRow('Подарки')]);
    const user = userEvent.setup();
    renderApp('/ideas');

    await user.click(await screen.findByRole('radio', { name: 'Закрытые' }));
    expect(await screen.findByText('Закрытых пока нет')).toBeInTheDocument();
    await user.click(within(screen.getByRole('banner')).getByRole('link', { name: /Семья/ }));
    await user.click(await screen.findByRole('link', { name: 'Идеи' }));

    expect(await screen.findByRole('radio', { name: 'Новые · 1' })).toBeChecked();
  });

  it('moves an Idea between segments when the other Member changes its status', async () => {
    const gifts = ideaRow('Подарки');
    syncServer.seed('idea', [gifts]);
    renderApp('/ideas');
    await waitFor(async () => {
      expect(await rows()).toEqual(['ПодаркиАнна · вчера']);
    });
    const announce = await liveUpdates();

    syncServer.change('idea', gifts.id, {
      status: 'in_progress',
      lastActivityAt: '2026-12-20T11:00:00Z',
    });
    announce();

    expect(await screen.findByText('Новых идей нет')).toBeInTheDocument();
    expect(screen.getByRole('radio', { name: 'В работе · 1' })).toBeInTheDocument();
  });
});

describe('«Новая идея»', () => {
  async function openSheet(user: UserEvent) {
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
    expect(sent?.id).toMatch(UUID_V4);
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

  it('lets its author follow a link in the details while it is «Новая», not starting to edit', async () => {
    const gifts = ideaRow('Подарки', { details: 'Как тут: https://example.com/plans' });
    syncServer.seed('idea', [gifts]);
    const user = userEvent.setup();
    renderApp(`/ideas/${gifts.id}`);

    const link = await screen.findByRole('link', { name: 'https://example.com/plans' });
    expect(link).toHaveAttribute('target', '_blank');
    await user.click(link);

    expect(screen.getByRole('textbox', { name: 'Подробнее' })).not.toHaveFocus();
    expect(link).toBeInTheDocument();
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

  it('shows its status as steps, the current one marked', async () => {
    const gifts = ideaRow('Подарки', { status: 'discussing' });
    syncServer.seed('idea', [gifts]);
    renderApp(`/ideas/${gifts.id}`);

    const steps = await screen.findByRole('group', { name: 'Статус' });
    expect(
      within(steps)
        .getAllByRole('button')
        .map((step) => step.textContent),
    ).toEqual(['Новая', 'Обсуждаем', 'В работе', 'Готово']);
    expect(within(steps).getByRole('button', { name: 'Обсуждаем' })).toHaveAttribute(
      'aria-current',
      'step',
    );
    expect(within(steps).getByRole('button', { name: 'Новая' })).not.toHaveAttribute(
      'aria-current',
    );
    expect(
      screen.getByText(
        'Статус меняется тапом по шагу. Если решили не делать — вместо «Готово» шаг «Не будем».',
      ),
    ).toBeInTheDocument();
  });

  it('shows «Не будем» in place of «Готово» for a declined Idea', async () => {
    const gifts = ideaRow('Подарки', { status: 'declined' });
    syncServer.seed('idea', [gifts]);
    renderApp(`/ideas/${gifts.id}`);

    const steps = await screen.findByRole('group', { name: 'Статус' });
    expect(
      within(steps)
        .getAllByRole('button')
        .map((step) => step.textContent),
    ).toEqual(['Новая', 'Обсуждаем', 'В работе', 'Не будем']);
    expect(within(steps).getByRole('button', { name: 'Не будем' })).toHaveAttribute(
      'aria-current',
      'step',
    );
  });

  it('lets any Member move the status by a step, after asking', async () => {
    const lights = ideaRow('Тёмная тема', { authorId: boris.id });
    syncServer.seed('idea', [lights]);
    const user = userEvent.setup();
    renderApp(`/ideas/${lights.id}`);

    const steps = await screen.findByRole('group', { name: 'Статус' });
    await user.click(within(steps).getByRole('button', { name: 'В работе' }));
    const sheet = await screen.findByRole('dialog', { name: 'Перевести в «В работе»?' });
    await user.click(within(sheet).getByRole('button', { name: 'Перевести' }));

    await waitFor(() => {
      expect(within(steps).getByRole('button', { name: 'В работе' })).toHaveAttribute(
        'aria-current',
        'step',
      );
    });
    await waitFor(() => {
      expect(syncServer.operations('idea')).toEqual([
        expect.objectContaining({ id: lights.id, op: 'upsert', fields: { status: 'in_progress' } }),
      ]);
    });
  });

  it('keeps the status when the question is cancelled', async () => {
    const gifts = ideaRow('Подарки');
    syncServer.seed('idea', [gifts]);
    const user = userEvent.setup();
    renderApp(`/ideas/${gifts.id}`);

    const steps = await screen.findByRole('group', { name: 'Статус' });
    await user.click(within(steps).getByRole('button', { name: 'Готово' }));
    const sheet = await screen.findByRole('dialog', { name: 'Перевести в «Готово»?' });
    await user.click(within(sheet).getByRole('button', { name: 'Отменить' }));

    await waitFor(() => {
      expect(screen.queryByRole('dialog')).not.toBeInTheDocument();
    });
    expect(within(steps).getByRole('button', { name: 'Новая' })).toHaveAttribute(
      'aria-current',
      'step',
    );
    expect(syncServer.operations('idea')).toEqual([]);
  });

  it('is its author’s to fix again once moved back to «Новая»', async () => {
    const gifts = ideaRow('Подарки', { status: 'done', details: 'Чтобы не забыть' });
    syncServer.seed('idea', [gifts]);
    const user = userEvent.setup();
    renderApp(`/ideas/${gifts.id}`);

    const steps = await screen.findByRole('group', { name: 'Статус' });
    expect(screen.queryByRole('button', { name: 'Удалить идею' })).not.toBeInTheDocument();
    await user.click(within(steps).getByRole('button', { name: 'Новая' }));
    await user.click(
      within(await screen.findByRole('dialog', { name: 'Перевести в «Новая»?' })).getByRole(
        'button',
        { name: 'Перевести' },
      ),
    );

    expect(await screen.findByRole('textbox', { name: 'Коротко' })).toHaveValue('Подарки');
    expect(screen.getByRole('button', { name: 'Удалить идею' })).toBeInTheDocument();
    await user.click(within(steps).getByRole('button', { name: 'Обсуждаем' }));
    await user.click(
      within(await screen.findByRole('dialog', { name: 'Перевести в «Обсуждаем»?' })).getByRole(
        'button',
        { name: 'Перевести' },
      ),
    );
    await waitFor(() => {
      expect(screen.queryByRole('textbox', { name: 'Коротко' })).not.toBeInTheDocument();
    });
    expect(screen.queryByRole('button', { name: 'Удалить идею' })).not.toBeInTheDocument();
  });

  it('follows the other Member moving the status', async () => {
    const gifts = ideaRow('Подарки');
    syncServer.seed('idea', [gifts]);
    renderApp(`/ideas/${gifts.id}`);
    const steps = await screen.findByRole('group', { name: 'Статус' });
    const announce = await liveUpdates();

    syncServer.change('idea', gifts.id, { status: 'discussing' });
    announce();

    await waitFor(() => {
      expect(within(steps).getByRole('button', { name: 'Обсуждаем' })).toHaveAttribute(
        'aria-current',
        'step',
      );
    });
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
