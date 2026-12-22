import { screen, waitFor, within } from '@testing-library/react';
import userEvent, { type UserEvent } from '@testing-library/user-event';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { anna, masha, moduleChoiceRow, sessionHandler } from '@/test/fixtures';
import { moduleLabels, moduleTile } from '@/test/home';
import { backLink } from '@/test/navBar';
import { upgradeStoreFrom } from '@/test/olderStore';
import { renderApp } from '@/test/renderApp';
import { server } from '@/test/server';
import { layOutRows } from '@/test/sortable';
import { reconnect, syncServer } from '@/test/syncServer';
import type { Module } from './modules';

// Module choices (ticket #234): a Member chooses on «Разделы» (Settings) which Modules their Home
// shows and in what order. Whether a Module shows and its place are stored apart, each only when
// the Member sets it. Anna is the Member on this device.

const PATH = '/settings/modules';
/** The tiles of a Member who never chose: «Рецепты», a trial Module (#252), isn't among them. */
const TODAY = ['Медкарта', 'Цели', 'Идеи', 'Ссылки', 'Поездки'];

/** The Modules of the app for one test, instead of the real catalog. */
const catalog = vi.hoisted(() => ({ modules: undefined as readonly Module[] | undefined }));
vi.mock('./modules', async (importOriginal) => {
  const real = await importOriginal<{ MODULES: readonly Module[] }>();
  return {
    get MODULES() {
      return catalog.modules ?? real.MODULES;
    },
  };
});

/** Two live Modules and «Рецепты», a trial one or, once it is good, live. */
function withRecipes(state: 'trial' | 'live') {
  catalog.modules = [
    {
      id: 'medical',
      label: 'home.modules.medical',
      icon: 'heartPulse',
      color: 'red',
      state: 'live',
      path: '/medical',
    },
    {
      id: 'recipes',
      label: 'home.modules.recipes',
      icon: 'chefHat',
      color: 'green',
      state,
      path: '/recipes',
    },
    {
      id: 'ideas',
      label: 'home.modules.ideas',
      icon: 'lightbulb',
      color: 'purple',
      state: 'live',
      path: '/ideas',
    },
  ];
}

function toggle(name: string): Promise<HTMLElement> {
  return screen.findByRole('switch', { name });
}

/** The Modules on the screen «Разделы», in order, each «name on» or «name off». */
async function rows(): Promise<string[]> {
  await screen.findByRole('heading', { level: 1, name: 'Разделы' });
  const list = await screen.findByRole('list', { name: 'Разделы' });
  return within(list)
    .getAllByRole('listitem')
    .map((row) => {
      const handle = within(row).getByRole('button').getAttribute('aria-label') ?? '';
      const { checked } = within(row).getByRole<HTMLInputElement>('switch');
      return `${/«(.*)»/.exec(handle)?.[1] ?? ''} ${checked ? 'on' : 'off'}`;
    });
}

/** Moves the Module with the keyboard: `keys` between picking its handle up and putting it down. */
async function move(user: UserEvent, name: string, keys: string) {
  (await screen.findByRole('button', { name: `Переместить «${name}»` })).focus();
  await user.keyboard(`[Space]${keys}[Space]`);
}

async function showing(labels: string[]) {
  await waitFor(async () => {
    expect(await moduleLabels()).toEqual(labels);
  });
}

beforeEach(() => {
  document.cookie = 'XSRF-TOKEN=token-from-server';
  server.use(sessionHandler({ bootstrapRequired: false, member: anna }).handler);
  layOutRows();
});
afterEach(() => {
  catalog.modules = undefined;
  vi.restoreAllMocks();
});

describe('Home «Разделы»', () => {
  it('shows today’s Modules in today’s order to a Member who never chose', async () => {
    renderApp('/');

    expect(await moduleLabels()).toEqual(TODAY);
  });

  it('leaves out the hidden Modules, an upcoming one too, and follows the Member’s order', async () => {
    syncServer.seed('module_choice', [
      moduleChoiceRow('medical', { shown: false }),
      moduleChoiceRow('trips', { shown: false }),
      moduleChoiceRow('ideas', { position: 1 }),
      moduleChoiceRow('goals', { position: 2 }),
    ]);

    renderApp('/');

    // Those without a place come after, in the app's order.
    await showing(['Идеи', 'Цели', 'Ссылки']);
  });

  it('is not there at all with every Module hidden, and comes back with one', async () => {
    const ids = ['medical', 'goals', 'ideas', 'links', 'recipes', 'trips'];
    syncServer.seed(
      'module_choice',
      ids.map((id) => moduleChoiceRow(id, { shown: false })),
    );
    syncServer.seed('child', [masha]);
    const user = userEvent.setup();

    const app = renderApp('/');
    // «Дети» shows once the pull has landed, so the choices have too.
    await screen.findByRole('region', { name: 'Дети' });
    await waitFor(() => {
      expect(screen.queryByText('Разделы')).not.toBeInTheDocument();
    });
    expect(screen.queryByRole('link', { name: 'Изменить' })).not.toBeInTheDocument();

    await user.click(screen.getByRole('link', { name: 'Настройки' }));
    await user.click(await screen.findByRole('link', { name: 'Разделы' }));
    await user.click(await toggle('Идеи'));
    await app.router.navigate('/');

    await showing(['Идеи']);
  });

  it('ignores a choice of a Module this app doesn’t know', async () => {
    syncServer.seed('module_choice', [
      moduleChoiceRow('weather', { shown: true, position: 0 }),
      moduleChoiceRow('trips', { shown: false }),
    ]);

    const app = renderApp('/');
    await showing(TODAY.slice(0, 4));
    await app.router.navigate(PATH);

    expect(await rows()).toHaveLength(6);
  });
});

describe('The screen «Разделы»', () => {
  it('opens from «Изменить» on Home and goes back to it', async () => {
    const user = userEvent.setup();
    const app = renderApp('/');
    const section = await screen.findByRole('region', { name: 'Разделы' });

    await user.click(within(section).getByRole('link', { name: 'Изменить' }));

    expect(await screen.findByRole('heading', { level: 1, name: 'Разделы' })).toBeInTheDocument();
    expect(app.location()).toBe(PATH);
    expect(backLink()).toHaveAccessibleName('Семья');
    await user.click(backLink());
    expect(app.location()).toBe('/');
  });

  it('opens from its row in Settings, or by its address, and goes back to Settings', async () => {
    const user = userEvent.setup();
    const app = renderApp('/settings');

    await user.click(await screen.findByRole('link', { name: 'Разделы' }));

    expect(await screen.findByRole('heading', { level: 1, name: 'Разделы' })).toBeInTheDocument();
    expect(app.location()).toBe(PATH);
    expect(backLink()).toHaveAccessibleName('Настройки');
    await user.click(backLink());
    expect(app.location()).toBe('/settings');
  });

  it('marks the upcoming Modules «Скоро» and «Рецепты» «Пробуем», and only those', async () => {
    renderApp(PATH);

    for (const name of ['Ссылки', 'Поездки']) {
      expect(await screen.findByRole('switch', { name })).toHaveAccessibleDescription('Скоро');
    }
    expect(screen.getByRole('switch', { name: 'Рецепты' })).toHaveAccessibleDescription('Пробуем');
    for (const name of ['Медкарта', 'Цели', 'Идеи']) {
      expect(screen.getByRole('switch', { name })).not.toHaveAccessibleDescription();
    }
    expect(screen.getAllByText('Скоро')).toHaveLength(2);
  });

  it('hides a Module, sending only that, and shows it again', async () => {
    const user = userEvent.setup();
    const app = renderApp(PATH);

    await user.click(await toggle('Цели'));

    const { id } = moduleChoiceRow('goals', {});
    await waitFor(() => {
      expect(syncServer.operations('module_choice')).toEqual([
        { table: 'module_choice', id, op: 'upsert', fields: { module: 'goals', shown: false } },
      ]);
    });
    await app.router.navigate('/');
    await showing(TODAY.filter((name) => name !== 'Цели'));

    await app.router.navigate(PATH);
    await waitFor(async () => {
      expect(await toggle('Цели')).not.toBeChecked();
    });
    await user.click(await toggle('Цели'));
    await waitFor(() => {
      expect(syncServer.operations('module_choice')[1]).toEqual({
        table: 'module_choice',
        id,
        op: 'upsert',
        fields: { shown: true },
      });
    });
    await app.router.navigate('/');
    await showing(TODAY);
  });

  it('moves a Module with the keyboard, storing places but no choice to show any', async () => {
    const user = userEvent.setup();
    const app = renderApp(PATH);

    await move(user, 'Идеи', '[ArrowUp][ArrowUp]');

    await waitFor(async () => {
      expect(await rows()).toEqual([
        'Идеи on',
        'Медкарта on',
        'Цели on',
        'Ссылки on',
        'Рецепты off',
        'Поездки on',
      ]);
    });
    await waitFor(() => {
      expect(syncServer.rows('module_choice')).toHaveLength(6);
    });
    for (const operation of syncServer.operations('module_choice')) {
      expect(operation.fields).not.toHaveProperty('shown');
    }
    await app.router.navigate('/');
    await showing(['Идеи', 'Медкарта', 'Цели', 'Ссылки', 'Поездки']);
  });

  it('sends one place for the next move, once each Module has one', async () => {
    syncServer.seed(
      'module_choice',
      ['trips', 'medical', 'goals', 'ideas', 'links', 'recipes'].map((id, index) =>
        moduleChoiceRow(id, { position: index }),
      ),
    );
    const user = userEvent.setup();
    const app = renderApp('/');
    await showing(['Поездки', ...TODAY.slice(0, 4)]);
    await app.router.navigate(PATH);

    await move(user, 'Цели', '[ArrowDown]');

    await waitFor(() => {
      expect(syncServer.operations('module_choice')).toEqual([
        {
          table: 'module_choice',
          id: moduleChoiceRow('goals', {}).id,
          op: 'upsert',
          fields: { position: 3.5 },
        },
      ]);
    });
  });

  it('moves a Module between two in the same place (moved on two devices offline)', async () => {
    syncServer.seed('module_choice', [
      moduleChoiceRow('ideas', { position: 1 }),
      moduleChoiceRow('medical', { position: 2 }),
      moduleChoiceRow('goals', { position: 2 }),
    ]);
    const user = userEvent.setup();
    const app = renderApp('/');
    await showing(['Идеи', 'Медкарта', 'Цели', 'Ссылки', 'Поездки']);
    await app.router.navigate(PATH);

    await move(user, 'Ссылки', '[ArrowUp]');
    await app.router.navigate('/');

    await showing(['Идеи', 'Медкарта', 'Ссылки', 'Цели', 'Поездки']);
  });

  it.each([
    ['a device that has just logged in', undefined],
    ['an app just updated from before Module choices', 19],
  ])(
    'waits for the first pull on %s, so a move keeps the order set elsewhere',
    async (_, version) => {
      if (version !== undefined) {
        await upgradeStoreFrom(version, async (older) => {
          await older.table('meta').bulkPut([
            { key: 'version', value: 1 },
            { key: 'tables', value: ['member', 'pin'] },
          ]);
        });
      }
      syncServer.seed('module_choice', [
        moduleChoiceRow('trips', { position: 1 }),
        moduleChoiceRow('recipes', { shown: true, position: 2 }),
      ]);
      const release = syncServer.holdPulls();
      const user = userEvent.setup();

      const app = renderApp(PATH);
      await screen.findByRole('heading', { level: 1, name: 'Разделы' });
      await waitFor(() => {
        expect(syncServer.pulls).toHaveLength(1);
      });
      // Let the screen read the store as it is before the pull.
      await new Promise((resolve) => setTimeout(resolve, 50));
      expect(screen.queryByRole('switch')).not.toBeInTheDocument();

      release();
      await move(user, 'Рецепты', '[ArrowUp]');
      await app.router.navigate('/');
      await showing(['Рецепты', 'Поездки', 'Медкарта', 'Цели', 'Идеи', 'Ссылки']);
    },
  );

  it('works offline, and sends the changes when the server is back', async () => {
    const user = userEvent.setup();
    const app = renderApp(PATH);
    await toggle('Поездки');
    syncServer.goOffline();

    await user.click(await toggle('Поездки'));
    await move(user, 'Цели', '[ArrowUp]');
    await app.router.navigate('/');

    const chosen = ['Цели', 'Медкарта', 'Идеи', 'Ссылки'];
    await showing(chosen);
    expect(syncServer.operations('module_choice')).toEqual([]);

    reconnect();

    await waitFor(() => {
      expect(syncServer.row('module_choice', moduleChoiceRow('trips', {}).id)).toMatchObject({
        module: 'trips',
        shown: false,
      });
    });
    await showing(chosen);
  });

  it('follows the Member’s other device', async () => {
    syncServer.seed('module_choice', [moduleChoiceRow('goals', { shown: true })]);
    renderApp('/');
    await showing(TODAY);

    syncServer.change('module_choice', moduleChoiceRow('goals', {}).id, { shown: false });
    syncServer.seed('module_choice', [moduleChoiceRow('trips', { position: 1 })]);
    reconnect();

    await showing(['Поездки', 'Медкарта', 'Идеи', 'Ссылки']);
  });
});

describe('A trial Module', () => {
  it('has no tile by default, a switch marked «Пробуем», and a tile once turned on', async () => {
    withRecipes('trial');
    const user = userEvent.setup();
    const app = renderApp('/');
    await showing(['Медкарта', 'Идеи']);

    await app.router.navigate(PATH);
    const recipes = await toggle('Рецепты');
    expect(recipes).not.toBeChecked();
    expect(recipes).toHaveAccessibleDescription('Пробуем');
    expect(await toggle('Идеи')).not.toHaveAccessibleDescription();
    await user.click(recipes);
    await app.router.navigate('/');

    await showing(['Медкарта', 'Рецепты', 'Идеи']);
    expect(await moduleTile('Рецепты')).toHaveAttribute('href', '/recipes');
  });

  it('shows once live for a Member who never chose, one who had set an order included', async () => {
    withRecipes('trial');
    const user = userEvent.setup();
    const app = renderApp(PATH);
    await move(user, 'Идеи', '[ArrowUp][ArrowUp]');
    await waitFor(async () => {
      expect(await rows()).toEqual(['Идеи on', 'Медкарта on', 'Рецепты off']);
    });
    app.unmount();

    withRecipes('live');
    renderApp('/');

    await showing(['Идеи', 'Медкарта', 'Рецепты']);
  });

  it('stays hidden once live for a Member who turned it on and off again', async () => {
    withRecipes('trial');
    const user = userEvent.setup();
    const app = renderApp(PATH);
    await user.click(await toggle('Рецепты'));
    await waitFor(() => {
      expect(syncServer.operations('module_choice')).toHaveLength(1);
    });
    await user.click(await toggle('Рецепты'));
    await waitFor(() => {
      expect(syncServer.operations('module_choice')).toHaveLength(2);
    });
    app.unmount();

    withRecipes('live');
    renderApp('/');

    await showing(['Медкарта', 'Идеи']);
  });
});

describe('A Module added after the Member set an order', () => {
  it('comes last, and gets a place with the next move', async () => {
    syncServer.seed('module_choice', [
      moduleChoiceRow('medical', { position: 2 }),
      moduleChoiceRow('ideas', { position: 1 }),
    ]);
    withRecipes('live');
    const user = userEvent.setup();
    const app = renderApp('/');
    await showing(['Идеи', 'Медкарта', 'Рецепты']);

    await app.router.navigate(PATH);
    await move(user, 'Рецепты', '[ArrowUp][ArrowUp]');
    await app.router.navigate('/');

    await showing(['Рецепты', 'Идеи', 'Медкарта']);
  });
});

describe('The local store', () => {
  it('upgrades from before Module choices, bringing the ones made on another device', async () => {
    await upgradeStoreFrom(19, async (older) => {
      await older.table('meta').put({ key: 'version', value: 1 });
    });
    syncServer.seed('module_choice', [moduleChoiceRow('trips', { shown: false })]);

    renderApp('/');

    await showing(TODAY.slice(0, 4));
  });
});
