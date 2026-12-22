import { screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import {
  anna,
  homeBlockRow,
  itemRow,
  listRow,
  masha,
  moduleChoiceRow,
  pinRow,
  sessionHandler,
} from '@/test/fixtures';
import {
  expectHomeBlocks,
  expectToday,
  homeChoiceRows,
  moduleLabels,
  moveHomeChoice,
  pinnedRows,
} from '@/test/home';
import { renderApp } from '@/test/renderApp';
import { server } from '@/test/server';
import { layOutRows } from '@/test/sortable';
import { reconnect, syncServer } from '@/test/syncServer';

// Home blocks (ticket #237): a Member chooses on «Главный экран» (Settings) which of «Разделы»,
// «Сегодня» and «Закреплённые» their Home shows and in what order; «Дети» always stays on top.
// Anna is the Member on this device; it is Tuesday 10 November 2026, 12:00.

const PATH = '/settings/modules';
const ALL = ['Дети', 'Разделы', 'Сегодня', 'Закреплённые'];

const chores = listRow(1, 'Дом', 'TODO');

/** The switch of a Home block or a Module: «Разделы» is a block, no Module has its name. */
function toggle(name: string): Promise<HTMLElement> {
  return screen.findByRole('switch', { name });
}

/** Waits until «Главный экран» lists the blocks so, each «name on» or «name off». */
async function expectBlockRows(rows: string[]) {
  await waitFor(async () => {
    expect(await homeChoiceRows('Блоки')).toEqual(rows);
  });
}

/** Waits until «Закреплённые» has its one List. */
async function expectPinned() {
  await waitFor(async () => {
    expect(await pinnedRows()).toEqual([expect.stringContaining('Дом')]);
  });
}

beforeEach(() => {
  vi.useFakeTimers({ toFake: ['Date'], now: new Date(2026, 10, 10, 12, 0) });
  document.cookie = 'XSRF-TOKEN=token-from-server';
  server.use(sessionHandler({ bootstrapRequired: false, member: anna }).handler);
  layOutRows();
  // Something for every block to show.
  syncServer.seed('child', [masha]);
  syncServer.seed('list', [chores]);
  syncServer.seed('pin', [pinRow(1, chores.id)]);
  syncServer.seed('item', [itemRow(1, chores.id, 'Полить цветы', { dueDate: '2026-11-10' })]);
});
afterEach(() => {
  vi.useRealTimers();
  vi.restoreAllMocks();
});

describe('Home’s blocks', () => {
  it('are all there, in the default order, for a Member who never chose', async () => {
    renderApp('/');

    await expectHomeBlocks(ALL);
  });

  it('follow the Member’s order, without the hidden ones; one without a place comes last', async () => {
    syncServer.seed('module_choice', [
      homeBlockRow('pinned', { position: 1 }),
      homeBlockRow('today', { shown: false }),
    ]);

    renderApp('/');

    await expectHomeBlocks(['Дети', 'Закреплённые', 'Разделы']);
  });

  it('can all be hidden, leaving «Дети» and the gear', async () => {
    syncServer.seed('module_choice', [
      homeBlockRow('modules', { shown: false }),
      homeBlockRow('today', { shown: false }),
      homeBlockRow('pinned', { shown: false }),
    ]);

    renderApp('/');

    await expectHomeBlocks(['Дети']);
    expect(screen.getByRole('link', { name: 'Настройки' })).toBeInTheDocument();
  });

  it('ignore a choice of a block, or a Module, this app doesn’t know', async () => {
    syncServer.seed('module_choice', [
      homeBlockRow('weather', { shown: true, position: 0 }),
      moduleChoiceRow('today', { shown: false }),
      homeBlockRow('pinned', { position: 1 }),
    ]);

    renderApp('/');

    await expectHomeBlocks(['Дети', 'Закреплённые', 'Разделы', 'Сегодня']);
  });
});

describe('The blocks on the screen «Главный экран»', () => {
  it('are above the Modules, each on, in the default order', async () => {
    renderApp(PATH);

    await expectBlockRows(['Разделы on', 'Сегодня on', 'Закреплённые on']);
    expect(
      screen.getAllByRole('heading', { level: 2 }).map((header) => header.textContent),
    ).toEqual(['Блоки', 'Разделы']);
    expect(screen.queryByRole('switch', { name: 'Дети' })).not.toBeInTheDocument();
  });

  it('are hidden with a switch, sending only that, and come back with what they had', async () => {
    const user = userEvent.setup();
    const app = renderApp('/');
    await expectHomeBlocks(ALL);
    const today = ['○ Полить цветыСегодня · Дом'];
    await expectToday(today);
    await expectPinned();
    await app.router.navigate(PATH);

    for (const name of ['Разделы', 'Сегодня', 'Закреплённые']) await user.click(await toggle(name));

    await waitFor(() => {
      expect(syncServer.operations('module_choice')).toEqual(
        ['modules', 'today', 'pinned'].map((block) => ({
          table: 'module_choice',
          id: homeBlockRow(block, {}).id,
          op: 'upsert',
          fields: { module: `block:${block}`, shown: false },
        })),
      );
    });
    await app.router.navigate('/');
    await expectHomeBlocks(['Дети']);

    // Settings is the way back.
    await user.click(screen.getByRole('link', { name: 'Настройки' }));
    await user.click(await screen.findByRole('link', { name: 'Главный экран' }));
    await expectBlockRows(['Разделы off', 'Сегодня off', 'Закреплённые off']);
    for (const name of ['Разделы', 'Сегодня', 'Закреплённые']) await user.click(await toggle(name));
    await app.router.navigate('/');

    await expectHomeBlocks(ALL);
    await expectToday(today);
    await expectPinned();
    expect(await moduleLabels()).toEqual([
      'Медкарта',
      'Цели',
      'Идеи',
      'Ссылки',
      'Рецепты',
      'Поездки',
    ]);
    expect(syncServer.operations('pin')).toEqual([]);
    expect(syncServer.operations('item')).toEqual([]);
  });

  it('move with the keyboard, storing places but no choice to show any, and no Module’s', async () => {
    const user = userEvent.setup();
    const app = renderApp(PATH);

    await moveHomeChoice(user, 'Закреплённые', '[ArrowUp][ArrowUp]');

    await expectBlockRows(['Закреплённые on', 'Разделы on', 'Сегодня on']);
    await waitFor(() => {
      expect(syncServer.operations('module_choice')).toHaveLength(3);
    });
    for (const operation of syncServer.operations('module_choice')) {
      expect(operation.fields).toEqual({
        module: expect.stringMatching(/^block:/) as string,
        position: expect.any(Number) as number,
      });
    }
    await app.router.navigate('/');
    await expectHomeBlocks(['Дети', 'Закреплённые', 'Разделы', 'Сегодня']);
  });

  it('change offline, and send the changes when the server is back', async () => {
    const user = userEvent.setup();
    const app = renderApp(PATH);
    await toggle('Сегодня');
    syncServer.goOffline();

    await user.click(await toggle('Сегодня'));
    await moveHomeChoice(user, 'Закреплённые', '[ArrowUp][ArrowUp]');
    await app.router.navigate('/');

    await expectHomeBlocks(['Дети', 'Закреплённые', 'Разделы']);
    expect(syncServer.operations('module_choice')).toEqual([]);

    reconnect();

    await waitFor(() => {
      expect(syncServer.row('module_choice', homeBlockRow('today', {}).id)).toMatchObject({
        module: 'block:today',
        shown: false,
      });
    });
    await expectHomeBlocks(['Дети', 'Закреплённые', 'Разделы']);
  });

  it('follow the Member’s other device', async () => {
    renderApp('/');
    await expectHomeBlocks(ALL);

    syncServer.seed('module_choice', [
      homeBlockRow('today', { position: 1 }),
      homeBlockRow('modules', { shown: false }),
    ]);
    reconnect();

    await expectHomeBlocks(['Дети', 'Сегодня', 'Закреплённые']);
  });
});

describe('Why «Разделы» isn’t on Home', () => {
  const ALL_OFF = 'Все разделы ниже выключены, поэтому блока «Разделы» на главной нет.';
  const BLOCK_OFF = 'Блок «Разделы» выключен, поэтому на главной нет ни одного раздела.';

  it('is said at the block while every Module is hidden, which its switch doesn’t change', async () => {
    syncServer.seed(
      'module_choice',
      ['medical', 'goals', 'ideas', 'links', 'recipes', 'trips'].map((id) =>
        moduleChoiceRow(id, { shown: false }),
      ),
    );
    const user = userEvent.setup();
    const app = renderApp(PATH);
    await waitFor(async () => {
      expect(await toggle('Разделы')).toHaveAccessibleDescription(ALL_OFF);
    });

    await user.click(await toggle('Разделы'));
    await waitFor(() => {
      expect(screen.queryByText(ALL_OFF)).not.toBeInTheDocument();
    });
    await user.click(await toggle('Разделы'));
    expect(await screen.findByText(ALL_OFF)).toBeInTheDocument();
    expect(await toggle('Идеи')).not.toBeChecked();
    await app.router.navigate('/');
    await expectHomeBlocks(['Дети', 'Сегодня', 'Закреплённые']);

    await app.router.navigate(PATH);
    await user.click(await toggle('Идеи'));
    await waitFor(() => {
      expect(screen.queryByText(ALL_OFF)).not.toBeInTheDocument();
    });
    await app.router.navigate('/');
    await expectHomeBlocks(ALL);
  });

  it('is said at the Modules while the block is hidden', async () => {
    const user = userEvent.setup();
    renderApp(PATH);
    await toggle('Разделы');
    expect(screen.queryByText(BLOCK_OFF)).not.toBeInTheDocument();

    await user.click(await toggle('Разделы'));

    expect(await screen.findByText(BLOCK_OFF)).toBeInTheDocument();
    expect(await toggle('Идеи')).toBeChecked();
  });
});
