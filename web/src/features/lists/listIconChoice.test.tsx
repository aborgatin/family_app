import { screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { beforeEach, describe, expect, it } from 'vitest';
import { anna, boris, childListRow, masha, sessionHandler } from '@/test/fixtures';
import { listIconOf } from '@/test/listIcon';
import { renderApp } from '@/test/renderApp';
import { server } from '@/test/server';
import { syncServer } from '@/test/syncServer';

// A List icon chosen per List (spec #13, ticket #212): a picture and a colour of its own, the same
// for both Members, or none (the List kind's icon). Chosen in «Настройки списка» («Иконка») and in
// the new List sheet. The rows checked are a Child page's «Списки», which every List row shares.

/** The picture and colour of each row's icon square in Маша's «Списки», top to bottom. */
async function listIcons() {
  return within(await screen.findByRole('region', { name: 'Списки' }))
    .queryAllByRole('link')
    .map(listIconOf);
}

async function mashasPage() {
  const app = renderApp(`/children/${masha.id}`);
  await screen.findByRole('heading', { level: 1, name: 'Маша' });
  return app;
}

beforeEach(() => {
  document.cookie = 'XSRF-TOKEN=token-from-server';
  server.use(sessionHandler({ bootstrapRequired: false, member: anna }).handler);
  syncServer.seed('child', [masha]);
});

describe('A List’s row', () => {
  it('shows the List’s own icon, and its kind’s while it has none or one this app doesn’t know', async () => {
    syncServer.seed('list', [
      childListRow(1, 'А Поездка', 'TODO', { icon: 'plane', iconColor: 'teal' }),
      childListRow(2, 'Б Школа', 'TODO', { icon: null, iconColor: null }),
      childListRow(3, 'В Желания', 'WISH'),
      childListRow(4, 'Г Новое', 'WISH', { icon: 'rocket', iconColor: 'gold' }),
      childListRow(5, 'Д Цвет', 'TODO', { iconColor: 'red' }),
    ]);

    await mashasPage();

    await waitFor(async () => {
      expect(await listIcons()).toEqual([
        'plane/teal',
        'listChecks/blue',
        'gift/pink',
        'gift/pink',
        'listChecks/red',
      ]);
    });
  });
});

describe('«Иконка» in «Настройки списка»', () => {
  it('shows the List’s icon and opens the choice, which saves each pick at once, only the field picked, whoever owns the List', async () => {
    const school = childListRow(1, 'Школа', 'TODO', { ownerId: boris.id });
    syncServer.seed('list', [school]);
    const user = userEvent.setup();
    const app = renderApp(`/lists/${school.id}/settings`);

    const row = await screen.findByRole('button', { name: 'Иконка' });
    await waitFor(() => {
      expect(listIconOf(row)).toBe('listChecks/blue');
    });
    await user.click(row);
    const sheet = screen.getByRole('dialog', { name: 'Иконка' });
    const colors = within(sheet).getByRole('radiogroup', { name: 'Цвет' });
    const pictures = within(sheet).getByRole('radiogroup', { name: 'Значок' });
    expect(within(colors).getByRole('radio', { name: 'Синий' })).toBeChecked();
    expect(within(pictures).getByRole('radio', { name: 'Чек-лист' })).toBeChecked();
    expect(within(pictures).getAllByRole('radio')).toHaveLength(30);

    await user.click(within(colors).getByRole('radio', { name: 'Фиолетовый' }));
    await waitFor(() => {
      expect(listIconOf(within(pictures).getByRole('radio', { name: 'Звезда' }))).toBe(
        'star/purple',
      );
    });
    await user.click(within(pictures).getByRole('radio', { name: 'Звезда' }));
    await waitFor(() => {
      expect(within(pictures).getByRole('radio', { name: 'Звезда' })).toBeChecked();
    });
    await waitFor(() => {
      expect(syncServer.operations('list').map((op) => op.fields)).toEqual([
        { iconColor: 'purple' },
        { icon: 'star' },
      ]);
    });
    await user.click(within(sheet).getByRole('button', { name: 'Готово' }));

    expect(screen.queryByRole('dialog', { name: 'Иконка' })).not.toBeInTheDocument();
    await waitFor(() => {
      expect(listIconOf(screen.getByRole('button', { name: 'Иконка' }))).toBe('star/purple');
    });
    await app.router.navigate(`/children/${masha.id}`);
    await waitFor(async () => {
      expect(await listIcons()).toEqual(['star/purple']);
    });
  });
});

describe('A refused List icon', () => {
  it.each([
    ['list.icon_invalid', 'Не удалось сохранить: такой иконки нет, обновите приложение'],
    [
      'list.icon_color_invalid',
      'Не удалось сохранить: такого цвета иконки нет, обновите приложение',
    ],
  ])('says why for %s, and shows the server’s icon again', async (code, message) => {
    const school = childListRow(1, 'Школа', 'TODO');
    syncServer.seed('list', [school]);
    syncServer.rejectWhen((op) => op.table === 'list' && { code });
    const user = userEvent.setup();
    renderApp(`/lists/${school.id}/settings`);

    await user.click(await screen.findByRole('button', { name: 'Иконка' }));
    await user.click(screen.getByRole('radio', { name: 'Звезда' }));

    expect(await screen.findByText(message)).toBeInTheDocument();
    await waitFor(() => {
      expect(screen.getByRole('radio', { name: 'Чек-лист' })).toBeChecked();
    });
  });
});

describe('The new List sheet', () => {
  it('offers the kind’s icon next to the name and creates the List with the one chosen', async () => {
    const user = userEvent.setup();
    await mashasPage();
    await user.click(
      await within(await screen.findByRole('region', { name: 'Списки' })).findByRole('button', {
        name: 'Добавить список',
      }),
    );
    const newList = screen.getByRole('dialog', { name: 'Новый список' });
    await user.type(within(newList).getByRole('textbox', { name: 'Название' }), 'Ёлка');
    await user.click(within(newList).getByRole('radio', { name: 'Желания' }));
    const iconButton = within(newList).getByRole('button', { name: 'Иконка' });
    expect(listIconOf(iconButton)).toBe('gift/pink');

    await user.click(iconButton);
    const choice = screen.getByRole('dialog', { name: 'Иконка' });
    await user.click(within(choice).getByRole('radio', { name: 'Ёлка' }));
    await user.click(within(choice).getByRole('radio', { name: 'Зелёный' }));
    await user.click(within(choice).getByRole('button', { name: 'Готово' }));

    expect(screen.queryByRole('dialog', { name: 'Иконка' })).not.toBeInTheDocument();
    expect(screen.getByRole('dialog', { name: 'Новый список' })).toBeInTheDocument();
    expect(listIconOf(within(newList).getByRole('button', { name: 'Иконка' }))).toBe('tree/green');
    await user.click(within(newList).getByRole('button', { name: 'Готово' }));

    await waitFor(() => {
      expect(syncServer.operations('list').map((op) => op.fields)).toEqual([
        {
          name: 'Ёлка',
          kind: 'WISH',
          visibility: 'SHARED',
          childId: masha.id,
          icon: 'tree',
          iconColor: 'green',
        },
      ]);
    });
    await waitFor(async () => {
      expect(await listIcons()).toEqual(['tree/green']);
    });
  });

  it('keeps the kind’s picture when only a colour is chosen', async () => {
    const user = userEvent.setup();
    await mashasPage();
    await user.click(
      await within(await screen.findByRole('region', { name: 'Списки' })).findByRole('button', {
        name: 'Добавить список',
      }),
    );
    const newList = screen.getByRole('dialog', { name: 'Новый список' });
    await user.type(within(newList).getByRole('textbox', { name: 'Название' }), 'Школа');
    await user.click(within(newList).getByRole('button', { name: 'Иконка' }));
    const choice = screen.getByRole('dialog', { name: 'Иконка' });
    await user.click(within(choice).getByRole('radio', { name: 'Красный' }));
    await user.click(within(choice).getByRole('button', { name: 'Готово' }));
    await user.click(within(newList).getByRole('radio', { name: 'TODO' }));
    expect(listIconOf(within(newList).getByRole('button', { name: 'Иконка' }))).toBe(
      'listChecks/red',
    );
    await user.click(within(newList).getByRole('button', { name: 'Готово' }));

    await waitFor(() => {
      expect(syncServer.operations('list').map((op) => op.fields)).toEqual([
        { name: 'Школа', kind: 'TODO', visibility: 'SHARED', childId: masha.id, iconColor: 'red' },
      ]);
    });
    await waitFor(async () => {
      expect(await listIcons()).toEqual(['listChecks/red']);
    });
  });
});
