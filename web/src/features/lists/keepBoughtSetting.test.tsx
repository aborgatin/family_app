import { screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { beforeEach, describe, expect, it } from 'vitest';
import { FakeEventSource } from '@/test/eventSource';
import { anna, boris, sessionHandler } from '@/test/fixtures';
import { renderApp } from '@/test/renderApp';
import { server } from '@/test/server';
import { syncServer } from '@/test/syncServer';

// Keep bought in place (spec #145, ticket #147): a Shopping list's choice, the same for both
// Members, stored on the List (`keepBoughtInPlace`). «Настройки списка» shows it as the switch
// «Переносить купленное вниз», which is its negation: on while the List does not keep bought in
// place. It saves through the Outbox like the List's other settings, so it works offline.

/** A List row as the pull sends it. */
function list(n: number, name: string, kind: 'SHOPPING' | 'TODO' | 'WISH') {
  return {
    id: `1157a000-0000-4000-8000-0000000000${String(n).padStart(2, '0')}`,
    name,
    kind,
    visibility: 'SHARED',
    unnamedCategoryPosition: 0,
    ownerId: anna.id,
    createdAt: '2026-11-01T10:00:00Z',
    keepBoughtInPlace: false,
  };
}

const gifts = list(1, 'Подарки', 'SHOPPING');

const FOOTER =
  'Выключите, чтобы купленное оставалось в своей категории — например, в списке подарков.';

async function openSettings(listId: string) {
  renderApp(`/lists/${listId}/settings`);
  await screen.findByRole('heading', { level: 1, name: 'Настройки списка' });
}

function moveSwitch() {
  return screen.findByRole('switch', { name: 'Переносить купленное вниз' });
}

beforeEach(() => {
  document.cookie = 'XSRF-TOKEN=token-from-server';
  server.use(sessionHandler({ bootstrapRequired: false, member: anna }).handler);
});

describe('«Переносить купленное вниз» in «Настройки списка»', () => {
  it('is on for a Shopping list, under «Категории», with the footer saying when to turn it off', async () => {
    syncServer.seed('list', [gifts]);

    await openSettings(gifts.id);

    const toggle = await moveSwitch();
    expect(toggle).toBeChecked();
    const categories = screen.getByRole('link', { name: 'Категории' });
    expect(
      categories.compareDocumentPosition(toggle) & Node.DOCUMENT_POSITION_FOLLOWING,
    ).toBeTruthy();
    expect(screen.getByText(FOOTER)).toBeInTheDocument();
  });

  it('is on for a Shopping list pulled before the field existed', async () => {
    const older: Partial<typeof gifts> = { ...gifts };
    delete older.keepBoughtInPlace;
    syncServer.seed('list', [{ ...older, id: gifts.id }]);

    await openSettings(gifts.id);

    expect(await moveSwitch()).toBeChecked();
  });

  it('is off for a List that keeps bought in place', async () => {
    syncServer.seed('list', [{ ...gifts, keepBoughtInPlace: true }]);

    await openSettings(gifts.id);

    await waitFor(async () => {
      expect(await moveSwitch()).not.toBeChecked();
    });
  });

  it.each([
    ['a Todo list', list(2, 'Дом', 'TODO')],
    ['a Wish list', list(3, 'Желания', 'WISH')],
  ])('is absent on %s', async (_, shown) => {
    syncServer.seed('list', [shown]);

    await openSettings(shown.id);

    expect(await screen.findByRole('textbox', { name: 'Название' })).toHaveValue(shown.name);
    expect(
      screen.queryByRole('switch', { name: 'Переносить купленное вниз' }),
    ).not.toBeInTheDocument();
    expect(screen.queryByText(FOOTER)).not.toBeInTheDocument();
  });

  it('sends one List upsert per flip, whoever owns the List', async () => {
    syncServer.seed('list', [{ ...gifts, ownerId: boris.id }]);
    const user = userEvent.setup();

    await openSettings(gifts.id);
    await user.click(await moveSwitch());

    await waitFor(async () => {
      expect(await moveSwitch()).not.toBeChecked();
    });
    await waitFor(() => {
      expect(syncServer.operations('list')).toEqual([
        { table: 'list', id: gifts.id, op: 'upsert', fields: { keepBoughtInPlace: true } },
      ]);
    });

    await user.click(await moveSwitch());

    await waitFor(() => {
      expect(syncServer.operations('list').map((op) => op.fields)).toEqual([
        { keepBoughtInPlace: true },
        { keepBoughtInPlace: false },
      ]);
    });
    expect(await moveSwitch()).toBeChecked();
  });

  it('works offline at once and is sent when the server is back', async () => {
    syncServer.seed('list', [gifts]);
    const user = userEvent.setup();

    await openSettings(gifts.id);
    await moveSwitch();
    syncServer.goOffline();
    await user.click(await moveSwitch());

    await waitFor(async () => {
      expect(await moveSwitch()).not.toBeChecked();
    });
    expect(syncServer.operations('list')).toEqual([]);

    syncServer.goOnline();
    window.dispatchEvent(new Event('online'));
    await waitFor(() => {
      expect(syncServer.operations('list')).toEqual([
        { table: 'list', id: gifts.id, op: 'upsert', fields: { keepBoughtInPlace: true } },
      ]);
    });
    expect(await moveSwitch()).not.toBeChecked();
  });

  it('says why when the server refuses it, and shows the server’s copy again', async () => {
    syncServer.seed('list', [gifts]);
    syncServer.rejectWhen((op) => op.table === 'list' && { code: 'list.keep_bought_not_shopping' });
    const user = userEvent.setup();

    await openSettings(gifts.id);
    await user.click(await moveSwitch());

    expect(
      await screen.findByText(
        'Не удалось сохранить: оставлять купленное на месте можно только в списке покупок',
      ),
    ).toBeInTheDocument();
    await waitFor(async () => {
      expect(await moveSwitch()).toBeChecked();
    });
  });

  it('follows the other Member’s change after a live update', async () => {
    syncServer.seed('list', [gifts]);

    await openSettings(gifts.id);
    expect(await moveSwitch()).toBeChecked();
    await waitFor(() => {
      expect(FakeEventSource.instances).not.toHaveLength(0);
    });
    const sse = FakeEventSource.latest();
    sse.open();

    syncServer.change('list', gifts.id, { keepBoughtInPlace: true });
    sse.emit('changed', JSON.stringify({ version: syncServer.latestVersion }));

    await waitFor(async () => {
      expect(await moveSwitch()).not.toBeChecked();
    });
  });
});
