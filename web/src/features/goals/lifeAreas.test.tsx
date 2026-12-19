import { screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { anna, boris, invitesHandler, membersHandler, sessionHandler } from '@/test/fixtures';
import { goalsProfileRow, goalsSwitchServer, lifeAreaRow, STARTER_AREAS } from '@/test/goals';
import { upgradeStoreFrom } from '@/test/olderStore';
import { renderApp } from '@/test/renderApp';
import { server } from '@/test/server';
import { syncServer } from '@/test/syncServer';

// The Life area editor «Сферы» (spec #151, ticket #155): `/goals/areas`, from «⋯» on the hub. The
// Member renames, reorders, deletes and adds Life areas and gives each an Anchor («Подсказка»).

const AREAS = 'Сферы';
const UUID = /^[0-9a-f]{8}-[0-9a-f]{4}-4[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$/;

const health = lifeAreaRow(1, 'Здоровье и спорт', { anchor: '8 — тренируюсь 3 раза в неделю' });
const work = lifeAreaRow(2, 'Работа');
const money = lifeAreaRow(3, 'Деньги');

beforeEach(() => {
  document.cookie = 'XSRF-TOKEN=token-from-server';
  server.use(sessionHandler({ bootstrapRequired: false, member: anna }).handler);
  server.use(membersHandler([anna, boris]), invitesHandler([]));
});
afterEach(() => {
  document.cookie = 'XSRF-TOKEN=; expires=Thu, 01 Jan 1970 00:00:00 GMT';
});

function seedAreas(...areas: ReturnType<typeof lifeAreaRow>[]) {
  syncServer.seed('goals_profile', [goalsProfileRow(true)]);
  if (areas.length > 0) syncServer.seed('life_area', areas);
}

async function section() {
  return screen.findByRole('region', { name: AREAS });
}

async function areaList() {
  return within(await section()).findByRole('list', { name: AREAS });
}

/** The names shown, top to bottom (a text field out of edit mode, text in edit mode). */
async function names() {
  return within(await areaList())
    .getAllByRole('listitem')
    .map((row) => row.querySelector('input')?.value ?? row.textContent);
}

async function showing(expected: readonly string[]) {
  await waitFor(async () => {
    expect(await names()).toEqual(expected);
  });
}

async function nameField(name: string) {
  return within(await areaList()).findByRole('textbox', { name: `Название сферы «${name}»` });
}

async function startEditing(user: ReturnType<typeof userEvent.setup>) {
  await areaList();
  await user.click(within(await section()).getByRole('button', { name: 'Изменить' }));
}

describe('Opening «Сферы»', () => {
  it('opens from «⋯» → «Сферы» on the hub, back to the hub', async () => {
    seedAreas(health);
    const user = userEvent.setup();
    const app = renderApp('/goals');

    await screen.findByRole('heading', { level: 1, name: 'Цели и сферы' });
    await user.click(within(screen.getByRole('banner')).getByRole('button', { name: 'Ещё' }));
    await user.click(await screen.findByRole('menuitem', { name: 'Сферы' }));

    expect(app.location()).toBe('/goals/areas');
    expect(await screen.findByRole('heading', { level: 1, name: AREAS })).toBeInTheDocument();
    await user.click(
      within(screen.getByRole('banner')).getByRole('link', { name: /Цели и сферы/ }),
    );
    expect(app.location()).toBe('/goals');
  });

  it('shows the starter set after the switch first goes on', async () => {
    goalsSwitchServer();
    const user = userEvent.setup();
    const app = renderApp('/settings');

    const toggle = await within(
      await screen.findByRole('region', { name: 'Цели и сферы' }),
    ).findByRole('switch', { name: 'Цели и сферы' });
    await user.click(toggle);
    await waitFor(() => {
      expect(toggle).toBeChecked();
    });
    await app.router.navigate('/goals/areas');

    await showing(STARTER_AREAS);
  });

  it('is not reachable while the switch is off: it goes to Home', async () => {
    syncServer.seed('goals_profile', [goalsProfileRow(false, true)]);
    syncServer.seed('life_area', [health]);

    const app = renderApp('/goals/areas');

    await waitFor(() => {
      expect(app.location()).toBe('/');
    });
  });
});

describe('The Life areas', () => {
  it('shows them in order, each with its Anchor under the name', async () => {
    seedAreas(money, health, work);

    renderApp('/goals/areas');

    await showing(['Здоровье и спорт', 'Работа', 'Деньги']);
    expect(
      within(await areaList()).getByText('8 — тренируюсь 3 раза в неделю'),
    ).toBeInTheDocument();
  });

  it('says so when there are none, still offering to add one', async () => {
    seedAreas();

    renderApp('/goals/areas');

    const areas = await section();
    expect(await within(areas).findByText('Сфер пока нет')).toBeInTheDocument();
    expect(within(areas).getByRole('button', { name: '+ Добавить' })).toBeInTheDocument();
    expect(within(areas).queryByRole('button', { name: 'Изменить' })).not.toBeInTheDocument();
  });

  it('renames one in place, sending only the name', async () => {
    seedAreas(health, work);
    const user = userEvent.setup();

    renderApp('/goals/areas');
    const name = await nameField('Работа');
    await user.clear(name);
    await user.type(name, 'Карьера');
    await user.tab();

    await waitFor(() => {
      expect(syncServer.operations('life_area')).toEqual([
        { table: 'life_area', id: work.id, op: 'upsert', fields: { name: 'Карьера' } },
      ]);
    });
  });

  it('gives one an Anchor («Подсказка»), sending only the Anchor', async () => {
    seedAreas(health, work);
    const user = userEvent.setup();

    renderApp('/goals/areas');
    await user.click(await nameField('Работа'));
    const anchor = await within(await areaList()).findByRole('textbox', {
      name: 'Подсказка к сфере «Работа»',
    });
    expect(anchor).toHaveAttribute('placeholder', 'Подсказка');
    await user.type(anchor, '8 — ухожу вовремя');
    await user.tab();

    await waitFor(() => {
      expect(syncServer.operations('life_area')).toEqual([
        { table: 'life_area', id: work.id, op: 'upsert', fields: { anchor: '8 — ухожу вовремя' } },
      ]);
    });
  });

  it('deletes one after «Удалить «Деньги»?»', async () => {
    seedAreas(health, work, money);
    const user = userEvent.setup();

    renderApp('/goals/areas');
    await startEditing(user);
    await user.click(within(await areaList()).getByRole('button', { name: 'Удалить «Деньги»' }));
    const sheet = screen.getByRole('dialog', { name: 'Удалить «Деньги»?' });
    await user.click(within(sheet).getByRole('button', { name: 'Удалить' }));

    await showing(['Здоровье и спорт', 'Работа']);
    await waitFor(() => {
      expect(syncServer.operations('life_area')).toEqual([
        { table: 'life_area', id: money.id, op: 'delete' },
      ]);
    });
  });
});

describe('Adding a Life area', () => {
  it('adds one at the end with «+ Добавить», with a name and an Anchor', async () => {
    seedAreas(health, work);
    const user = userEvent.setup();

    renderApp('/goals/areas');
    await user.click(await within(await section()).findByRole('button', { name: '+ Добавить' }));
    const sheet = await screen.findByRole('dialog', { name: 'Новая сфера' });
    await user.type(within(sheet).getByRole('textbox', { name: 'Название' }), ' Творчество ');
    await user.type(within(sheet).getByRole('textbox', { name: 'Подсказка' }), '8 — рисую');
    await user.click(within(sheet).getByRole('button', { name: 'Готово' }));

    await showing(['Здоровье и спорт', 'Работа', 'Творчество']);
    await waitFor(() => {
      expect(syncServer.operations('life_area')).toEqual([
        {
          table: 'life_area',
          id: expect.stringMatching(UUID) as string,
          op: 'upsert',
          fields: { name: 'Творчество', anchor: '8 — рисую', position: 3 },
        },
      ]);
    });
  });

  it('asks for a name', async () => {
    seedAreas();
    const user = userEvent.setup();

    renderApp('/goals/areas');
    await user.click(await within(await section()).findByRole('button', { name: '+ Добавить' }));
    const sheet = await screen.findByRole('dialog', { name: 'Новая сфера' });
    await user.click(within(sheet).getByRole('button', { name: 'Готово' }));

    expect(within(sheet).getByRole('textbox', { name: 'Название' })).toBeInvalid();
    expect(syncServer.operations('life_area')).toEqual([]);
  });

  it('adds more than nine: there is no limit', async () => {
    seedAreas(...STARTER_AREAS.map((name, index) => lifeAreaRow(index + 1, name)));
    const user = userEvent.setup();

    renderApp('/goals/areas');
    await showing(STARTER_AREAS);
    await user.click(within(await section()).getByRole('button', { name: '+ Добавить' }));
    const sheet = await screen.findByRole('dialog', { name: 'Новая сфера' });
    await user.type(within(sheet).getByRole('textbox', { name: 'Название' }), 'Творчество');
    await user.click(within(sheet).getByRole('button', { name: 'Готово' }));

    await showing([...STARTER_AREAS, 'Творчество']);
  });
});

describe('Reordering Life areas', () => {
  // jsdom has no layout: lay the list out as a column of 44px rows, so dnd-kit can tell which
  // row the dragged one is over.
  beforeEach(() => {
    vi.spyOn(Element.prototype, 'getBoundingClientRect').mockImplementation(function (
      this: Element,
    ) {
      const role = this.getAttribute('role');
      if (role === 'list') {
        return DOMRect.fromRect({ x: 0, y: 0, width: 390, height: this.children.length * 44 });
      }
      if (role !== 'listitem') return new DOMRect();
      const top = [...(this.parentElement?.children ?? [])].indexOf(this) * 44;
      return DOMRect.fromRect({ x: 0, y: top, width: 390, height: 44 });
    });
  });
  afterEach(() => {
    vi.restoreAllMocks();
  });

  it('moves one up with the keyboard in edit mode, sending only its position', async () => {
    seedAreas(health, work, money);
    const user = userEvent.setup();

    renderApp('/goals/areas');
    await nameField('Деньги');
    await startEditing(user);
    screen.getByRole('button', { name: 'Переместить «Деньги»' }).focus();
    await user.keyboard('[Space][ArrowUp][Space]');

    await showing(['Здоровье и спорт', 'Деньги', 'Работа']);
    await waitFor(() => {
      expect(syncServer.operations('life_area')).toEqual([
        { table: 'life_area', id: money.id, op: 'upsert', fields: { position: 1.5 } },
      ]);
    });
  });
});

describe('The store upgrade that adds Life areas', () => {
  it('keeps a change still waiting in the store of the app version before it', async () => {
    const chores = {
      id: '11570000-0000-4000-8000-000000000001',
      name: 'Дом',
      kind: 'TODO',
      visibility: 'SHARED',
    };
    // The store as the app before Life areas created it (schema version 10), with the Goals switch
    // on and a List renamed offline and not sent yet.
    await upgradeStoreFrom(10, async (older) => {
      await older.table('goals_profile').put(goalsProfileRow(true));
      await older.table('list').put({ ...chores, name: 'Дача' });
      await older
        .table('outbox')
        .add({ table: 'list', id: chores.id, op: 'upsert', fields: { name: 'Дача' } });
    });
    syncServer.seed('list', [chores]);
    seedAreas(health, work);

    renderApp('/goals/areas');

    await waitFor(() => {
      expect(syncServer.row('list', chores.id)).toMatchObject({ name: 'Дача' });
    });
    // The upgraded store has the new table: the pull brings the Life areas.
    await showing(['Здоровье и спорт', 'Работа']);
  });
});
