import { screen, waitFor, within } from '@testing-library/react';
import userEvent, { type UserEvent } from '@testing-library/user-event';
import { beforeEach, describe, expect, it } from 'vitest';
import { liveUpdates } from '@/test/eventSource';
import { anna, categoryRow, itemRow, listRow, sessionHandler } from '@/test/fixtures';
import { renderApp } from '@/test/renderApp';
import { server } from '@/test/server';
import { reconnect, syncServer } from '@/test/syncServer';

// Keep bought in place on the List screen (spec #145, ticket #148): a Shopping list that keeps
// bought in place shows its Done Items where they are, in their Category among the open ones in
// the order added, ticked and dimmed, with no «Куплено» section and no «Очистить».

const gifts = listRow(1, 'Подарки', 'SHOPPING', {
  unnamedCategoryPosition: 2,
  keepBoughtInPlace: true,
});

const newYear = categoryRow(1, gifts.id, 'Новый год', 1);
const fromUs = categoryRow(2, gifts.id, 'От нас', 3);

/** The id of the `n`th Item row (`itemRow`). */
function itemId(n: number) {
  return itemRow(n, gifts.id, '').id;
}

/** The section named `name`. */
function section(name: string) {
  return screen.findByRole('region', { name });
}

/** The Items' texts in the section named `name`, top to bottom, a Done one marked «✓». */
async function rowTexts(name: string) {
  const rows = within(await section(name)).queryAllByRole('listitem');
  return rows.map((row) => {
    const field = within(row).queryByRole('textbox', { name: /^Товар/ });
    const text = field === null ? row.textContent : (field.getAttribute('value') ?? '');
    const ticked = within(row).getByRole('checkbox').getAttribute('aria-checked') === 'true';
    return `${text}${ticked ? ' ✓' : ''}`;
  });
}

/** Moves the Item `text` from Category `from` to `to` with its Category chip, in edit mode. */
async function moveTo(user: UserEvent, text: string, from: string, to: string) {
  await user.click(await screen.findByRole('textbox', { name: `Товар «${text}»` }));
  await user.click(screen.getByRole('button', { name: `Категория: ${from}` }));
  await user.click(await screen.findByRole('menuitemradio', { name: to }));
}

/** The «Новый товар» field of the section named `name`. */
async function addField(name: string) {
  return within(await section(name)).findByRole('textbox', { name: 'Новый товар' });
}

/** Seeds the gift list: Новый год has Шарф, Книга (Done), Часы; От нас only Done Items. */
function seedGifts(list: Record<string, unknown> = gifts) {
  syncServer.seed('list', [{ ...gifts, ...list }]);
  syncServer.seed('category', [newYear, fromUs]);
  syncServer.seed('item', [
    itemRow(1, gifts.id, 'Шарф', { categoryId: newYear.id }),
    itemRow(2, gifts.id, 'Книга', { categoryId: newYear.id, done: true }),
    itemRow(3, gifts.id, 'Часы', { categoryId: newYear.id }),
    itemRow(4, gifts.id, 'Пазл', { categoryId: fromUs.id, done: true }),
    itemRow(5, gifts.id, 'Санки', { categoryId: fromUs.id, done: true }),
    itemRow(6, gifts.id, 'Открытка'),
  ]);
}

beforeEach(() => {
  document.cookie = 'XSRF-TOKEN=token-from-server';
  server.use(sessionHandler({ bootstrapRequired: false, member: anna }).handler);
});

describe('A Shopping list that keeps bought in place', () => {
  it('lists each Category’s open and Done Items together in the order added, with no «Куплено» and no «Очистить»', async () => {
    seedGifts();

    renderApp(`/lists/${gifts.id}`);

    await waitFor(async () => {
      expect(await rowTexts('Новый год')).toEqual(['Шарф', 'Книга ✓', 'Часы']);
    });
    expect(await rowTexts('От нас')).toEqual(['Пазл ✓', 'Санки ✓']);
    expect(await rowTexts('Без категории')).toEqual(['Открытка']);
    expect(
      within(await section('Новый год')).getByRole('checkbox', { name: 'Куплено «Книга»' }),
    ).toBeChecked();
    expect(screen.queryByRole('region', { name: 'Куплено' })).not.toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Очистить' })).not.toBeInTheDocument();
  });

  it('keeps an Item in place when ticked, offline too, and when unticked', async () => {
    seedGifts();
    const user = userEvent.setup();

    renderApp(`/lists/${gifts.id}`);
    const newYearItems = await section('Новый год');
    await within(newYearItems).findByRole('checkbox', { name: 'Куплено «Книга»' });
    syncServer.goOffline();

    await user.click(within(newYearItems).getByRole('checkbox', { name: 'Куплено «Шарф»' }));

    await waitFor(async () => {
      expect(await rowTexts('Новый год')).toEqual(['Шарф ✓', 'Книга ✓', 'Часы']);
    });
    expect(screen.queryByRole('region', { name: 'Куплено' })).not.toBeInTheDocument();

    await user.click(within(newYearItems).getByRole('checkbox', { name: 'Куплено «Книга»' }));

    await waitFor(async () => {
      expect(await rowTexts('Новый год')).toEqual(['Шарф ✓', 'Книга', 'Часы']);
    });

    reconnect();

    await waitFor(() => {
      expect(syncServer.row('item', itemId(2))).toMatchObject({ done: false });
    });
    expect(syncServer.row('item', itemId(1))).toMatchObject({ done: true });
    expect(await rowTexts('Новый год')).toEqual(['Шарф ✓', 'Книга', 'Часы']);
  });

  it('deletes a Done Item in place on its own, after the action sheet', async () => {
    seedGifts();
    const user = userEvent.setup();

    renderApp(`/lists/${gifts.id}`);
    const shown = await section('От нас');
    await within(shown).findByRole('checkbox', { name: 'Куплено «Санки»' });
    await user.click(within(shown).getByRole('button', { name: 'Изменить' }));
    await user.click(within(shown).getByRole('button', { name: 'Удалить «Пазл»' }));
    const sheet = screen.getByRole('dialog', { name: 'Удалить „Пазл“?' });
    await user.click(within(sheet).getByRole('button', { name: 'Удалить' }));

    await waitFor(() => {
      expect(syncServer.operations('item')).toEqual([
        { table: 'item', id: itemId(4), op: 'delete' },
      ]);
    });
    await waitFor(async () => {
      expect(await rowTexts('От нас')).toEqual(['Санки ✓']);
    });
  });

  it('works the same with only «Без категории»', async () => {
    syncServer.seed('list', [gifts]);
    syncServer.seed('item', [
      itemRow(1, gifts.id, 'Шарф'),
      itemRow(2, gifts.id, 'Книга', { done: true }),
      itemRow(3, gifts.id, 'Часы'),
    ]);
    const user = userEvent.setup();

    renderApp(`/lists/${gifts.id}`);
    await waitFor(async () => {
      expect(await rowTexts('Товары')).toEqual(['Шарф', 'Книга ✓', 'Часы']);
    });
    await user.click(screen.getByRole('checkbox', { name: 'Куплено «Часы»' }));

    await waitFor(async () => {
      expect(await rowTexts('Товары')).toEqual(['Шарф', 'Книга ✓', 'Часы ✓']);
    });
    expect(screen.queryByRole('region', { name: 'Куплено' })).not.toBeInTheDocument();
    expect(screen.queryByRole('button', { name: 'Очистить' })).not.toBeInTheDocument();
  });

  it('reopens a Done Item re-added in its own Category’s field in place, offline too', async () => {
    seedGifts();
    const user = userEvent.setup();

    renderApp(`/lists/${gifts.id}`);
    await within(await section('Новый год')).findByRole('checkbox', { name: 'Куплено «Книга»' });
    syncServer.goOffline();
    await user.type(await addField('Новый год'), 'книга{Enter}');

    await waitFor(async () => {
      expect(await rowTexts('Новый год')).toEqual(['Шарф', 'Книга', 'Часы']);
    });

    reconnect();

    await waitFor(() => {
      expect(syncServer.operations('item').map(({ id, fields }) => ({ id, fields }))).toEqual([
        { id: itemId(2), fields: { done: false, typed: true } },
      ]);
    });
  });

  it('moves a Done Item re-added in another Category’s field there', async () => {
    seedGifts();
    const user = userEvent.setup();

    renderApp(`/lists/${gifts.id}`);
    await within(await section('Новый год')).findByRole('checkbox', { name: 'Куплено «Книга»' });
    await user.type(await addField('От нас'), 'Книга{Enter}');

    await waitFor(async () => {
      expect(await rowTexts('От нас')).toEqual(['Книга', 'Пазл ✓', 'Санки ✓']);
    });
    expect(await rowTexts('Новый год')).toEqual(['Шарф', 'Часы']);
  });
});

describe('Editing a Done Item in place (ticket #150)', () => {
  it('renames it in place, offline too, sending only the text; it stays Done', async () => {
    seedGifts();
    const user = userEvent.setup();

    renderApp(`/lists/${gifts.id}`);
    const text = await screen.findByRole('textbox', { name: 'Товар «Книга»' });
    syncServer.goOffline();
    await user.clear(text);
    await user.type(text, 'Книга стихов{Enter}');

    await waitFor(async () => {
      expect(await rowTexts('Новый год')).toEqual(['Шарф', 'Книга стихов ✓', 'Часы']);
    });
    expect(syncServer.pushes).toEqual([]);

    reconnect();

    await waitFor(() => {
      expect(syncServer.operations('item')).toEqual([
        { table: 'item', id: itemId(2), op: 'upsert', fields: { text: 'Книга стихов' } },
      ]);
    });
  });

  it('keeps its name dimmed, with no strike-through, unlike an open Item’s', async () => {
    seedGifts();

    renderApp(`/lists/${gifts.id}`);
    const done = await screen.findByRole('textbox', { name: 'Товар «Книга»' });

    expect(done).toHaveClass('text-secondary-label');
    expect(done).not.toHaveClass('line-through');
    expect(screen.getByRole('textbox', { name: 'Товар «Шарф»' })).toHaveClass('text-label');
  });

  it('refuses an empty name without sending anything, as on an open Item', async () => {
    seedGifts();
    const user = userEvent.setup();

    renderApp(`/lists/${gifts.id}`);
    const text = await screen.findByRole('textbox', { name: 'Товар «Пазл»' });
    await user.clear(text);
    await user.keyboard('{Enter}');

    expect(text).toHaveAccessibleDescription('Заполните это поле');
    expect(syncServer.operations('item')).toEqual([]);
  });

  it('edits its «Описание», offline too, sending only the Description', async () => {
    seedGifts();
    const user = userEvent.setup();

    renderApp(`/lists/${gifts.id}`);
    await user.click(await screen.findByRole('textbox', { name: 'Товар «Книга»' }));
    syncServer.goOffline();
    await user.type(screen.getByRole('textbox', { name: 'Описание «Книга»' }), 'В твёрдой обложке');
    await user.tab();

    reconnect();

    await waitFor(() => {
      expect(syncServer.operations('item')).toEqual([
        {
          table: 'item',
          id: itemId(2),
          op: 'upsert',
          fields: { description: 'В твёрдой обложке' },
        },
      ]);
    });
    expect(screen.getByRole('checkbox', { name: 'Куплено «Книга»' })).toBeChecked();
  });

  it('moves it with the Category chip to another Category in the order added, still Done, offline too', async () => {
    seedGifts();
    const user = userEvent.setup();

    renderApp(`/lists/${gifts.id}`);
    await screen.findByRole('textbox', { name: 'Товар «Книга»' });
    syncServer.goOffline();
    await moveTo(user, 'Книга', 'Новый год', 'От нас');

    await waitFor(async () => {
      expect(await rowTexts('От нас')).toEqual(['Книга ✓', 'Пазл ✓', 'Санки ✓']);
    });
    expect(await rowTexts('Новый год')).toEqual(['Шарф', 'Часы']);

    reconnect();

    await waitFor(() => {
      expect(syncServer.operations('item')).toEqual([
        { table: 'item', id: itemId(2), op: 'upsert', fields: { categoryId: fromUs.id } },
      ]);
    });
  });

  it('says why a rejected rename wasn’t saved, as for an open Item, and shows the server’s name back, still Done', async () => {
    seedGifts();
    syncServer.rejectWhen((op) => op.table === 'item');
    const user = userEvent.setup();

    renderApp(`/lists/${gifts.id}`);
    const text = await screen.findByRole('textbox', { name: 'Товар «Книга»' });
    await user.clear(text);
    await user.type(text, 'Книга стихов{Enter}');

    expect(await screen.findByRole('alert')).toHaveTextContent('Не удалось сохранить');
    await waitFor(async () => {
      expect(await rowTexts('Новый год')).toEqual(['Шарф', 'Книга ✓', 'Часы']);
    });
  });

  it('says why a rejected move wasn’t saved and puts it back in its Category, still Done', async () => {
    seedGifts();
    syncServer.rejectWhen((op) => op.table === 'item' && { code: 'item.category_not_found' });
    const user = userEvent.setup();

    renderApp(`/lists/${gifts.id}`);
    await moveTo(user, 'Книга', 'Новый год', 'От нас');

    expect(await screen.findByRole('alert')).toHaveTextContent('Не удалось сохранить');
    await waitFor(async () => {
      expect(await rowTexts('Новый год')).toEqual(['Шарф', 'Книга ✓', 'Часы']);
    });
    expect(await rowTexts('От нас')).toEqual(['Пазл ✓', 'Санки ✓']);
  });

  it('moves it to «Без категории» by sending a null `categoryId`', async () => {
    seedGifts();
    const user = userEvent.setup();

    renderApp(`/lists/${gifts.id}`);
    await moveTo(user, 'Санки', 'От нас', 'Без категории');

    await waitFor(async () => {
      expect(await rowTexts('Без категории')).toEqual(['Санки ✓', 'Открытка']);
    });
    await waitFor(() => {
      expect(syncServer.operations('item').map((op) => op.fields)).toEqual([{ categoryId: null }]);
    });
  });
});

describe('The other Member’s change of the switch, pulled', () => {
  it('switches the layout both ways; back on, every Done Item is in «Куплено», where «Очистить» works', async () => {
    seedGifts({ keepBoughtInPlace: false });
    const user = userEvent.setup();

    renderApp(`/lists/${gifts.id}`);
    await waitFor(async () => {
      expect(await rowTexts('Куплено')).toHaveLength(3);
    });
    expect(await rowTexts('Новый год')).toEqual(['Шарф', 'Часы']);
    const sse = await liveUpdates();

    syncServer.change('list', gifts.id, { keepBoughtInPlace: true });
    sse.emit('changed', JSON.stringify({ version: syncServer.latestVersion }));

    await waitFor(async () => {
      expect(await rowTexts('Новый год')).toEqual(['Шарф', 'Книга ✓', 'Часы']);
    });
    expect(screen.queryByRole('region', { name: 'Куплено' })).not.toBeInTheDocument();

    syncServer.change('list', gifts.id, { keepBoughtInPlace: false });
    sse.emit('changed', JSON.stringify({ version: syncServer.latestVersion }));

    await waitFor(async () => {
      expect(await rowTexts('Куплено')).toHaveLength(3);
    });
    expect(await rowTexts('Новый год')).toEqual(['Шарф', 'Часы']);
    expect(await rowTexts('От нас')).toEqual([]);
    await user.click(within(await section('Куплено')).getByRole('button', { name: 'Очистить' }));
    const sheet = screen.getByRole('dialog', { name: 'Очистить 3 товара?' });
    await user.click(within(sheet).getByRole('button', { name: 'Очистить' }));

    await waitFor(() => {
      expect(syncServer.operations('item')).toHaveLength(3);
    });
    // The server may have the operations before the screen shows them (T3).
    await waitFor(() => {
      expect(screen.queryByRole('region', { name: 'Куплено' })).not.toBeInTheDocument();
    });
  });
});
