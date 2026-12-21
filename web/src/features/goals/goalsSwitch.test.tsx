import { screen, waitFor, within } from '@testing-library/react';
import { http, HttpResponse } from 'msw';
import userEvent from '@testing-library/user-event';
import { afterEach, beforeEach, describe, expect, it } from 'vitest';
import { FakeEventSource, liveUpdates } from '@/test/eventSource';
import {
  anna,
  boris,
  invitesHandler,
  listRow,
  membersHandler,
  sessionHandler,
} from '@/test/fixtures';
import { goalsProfileRow, goalsSwitchServer } from '@/test/goals';
import { network } from '@/test/network';
import { upgradeStoreFrom } from '@/test/olderStore';
import { moduleTile } from '@/test/home';
import { openMoreMenu, pickFromMoreMenu } from '@/test/navBar';
import { renderApp } from '@/test/renderApp';
import { server } from '@/test/server';
import { syncServer } from '@/test/syncServer';

// «Цели и сферы» (spec #151, ticket #154): the Goals switch in Settings, the hub it opens, and
// (spec #208) the «Цели» tile on Home, which opens the hub or, with the switch off, its offer to turn it on.

const TITLE = 'Цели и сферы';
const ABOUT = 'Колесо сфер, цели, привычки и итоги месяца. Видны только вам.';
const NEEDS_INTERNET = 'Нужен интернет, чтобы включить';
const NEEDS_INTERNET_TO_TURN_OFF = 'Нужен интернет, чтобы выключить';

beforeEach(() => {
  document.cookie = 'XSRF-TOKEN=token-from-server';
  server.use(sessionHandler({ bootstrapRequired: false, member: anna }).handler);
  server.use(membersHandler([anna, boris]), invitesHandler([]));
});
afterEach(() => {
  document.cookie = 'XSRF-TOKEN=; expires=Thu, 01 Jan 1970 00:00:00 GMT';
});

async function goalsSection() {
  return screen.findByRole('region', { name: TITLE });
}

async function goalsSwitch() {
  return within(await goalsSection()).findByRole('switch', { name: TITLE });
}

function announce(sse: FakeEventSource) {
  sse.emit('changed', JSON.stringify({ version: syncServer.latestVersion }));
}

/** The section right after the one named `name`. */
function sectionAfter(name: string) {
  const regions = screen.getAllByRole('region');
  return regions[regions.indexOf(screen.getByRole('region', { name })) + 1];
}

describe('Settings «Цели и сферы»', () => {
  it('is a section between «Ассистенты» and «Идеи», off, with its footer', async () => {
    renderApp('/settings');

    expect(await goalsSwitch()).not.toBeChecked();
    expect(within(await goalsSection()).getByText(ABOUT)).toBeInTheDocument();
    expect(sectionAfter('Ассистенты')).toBe(await goalsSection());
    expect(sectionAfter(TITLE)).toBe(screen.getByRole('region', { name: 'Идеи' }));
  });

  it('shows the switch on when the Member turned it on', async () => {
    syncServer.seed('goals_profile', [goalsProfileRow(true)]);

    renderApp('/settings');

    await waitFor(async () => {
      expect(await goalsSwitch()).toBeChecked();
    });
  });

  it('turns it on through the server, then off without asking', async () => {
    const saves = goalsSwitchServer();
    const user = userEvent.setup();
    renderApp('/settings');

    await user.click(await goalsSwitch());

    await waitFor(async () => {
      expect(await goalsSwitch()).toBeChecked();
    });
    expect(saves.received).toEqual([{ enabled: true }]);

    await user.click(await goalsSwitch());

    expect(screen.queryByRole('dialog')).not.toBeInTheDocument();
    await waitFor(async () => {
      expect(await goalsSwitch()).not.toBeChecked();
    });
    expect(saves.received).toEqual([{ enabled: true }, { enabled: false }]);
  });

  it('stays off offline and says it needs the internet', async () => {
    const saves = goalsSwitchServer();
    const user = userEvent.setup();
    renderApp('/settings');
    const toggle = await goalsSwitch();

    network.goOffline();
    await user.click(toggle);

    expect(await within(await goalsSection()).findByText(NEEDS_INTERNET)).toBeInTheDocument();
    expect(await goalsSwitch()).not.toBeChecked();
    expect(saves.received).toEqual([]);
  });

  it('stays on offline and says turning it off needs the internet', async () => {
    syncServer.seed('goals_profile', [goalsProfileRow(true)]);
    const saves = goalsSwitchServer();
    const user = userEvent.setup();
    renderApp('/settings');
    await waitFor(async () => {
      expect(await goalsSwitch()).toBeChecked();
    });

    network.goOffline();
    await user.click(await goalsSwitch());

    const section = await goalsSection();
    expect(await within(section).findByText(NEEDS_INTERNET_TO_TURN_OFF)).toBeInTheDocument();
    expect(within(section).queryByText(NEEDS_INTERNET)).not.toBeInTheDocument();
    expect(await goalsSwitch()).toBeChecked();
    expect(saves.received).toEqual([]);
  });
});

const OFFER =
  'Оценивайте сферы жизни раз в месяц, ставьте цели на год и отмечайте привычки. Это видно только вам.';

/** The hub's own content: its first section, the wheel card «Колесо баланса». */
async function hubShown() {
  expect(await screen.findByRole('heading', { level: 1, name: TITLE })).toBeInTheDocument();
  expect(
    await within(screen.getByRole('banner')).findByRole('button', { name: 'Ещё' }),
  ).toBeInTheDocument();
  expect(screen.queryByText(OFFER)).not.toBeInTheDocument();
}

describe('Home «Цели»', () => {
  it('is a tile after «Медкарта» while the switch was never turned on', async () => {
    renderApp('/');

    const tile = await moduleTile('Цели');
    const medical = screen.getByRole('link', { name: 'Медкарта' });
    expect(medical.compareDocumentPosition(tile) & Node.DOCUMENT_POSITION_FOLLOWING).toBeTruthy();
  });

  it('opens the hub directly while the switch is on', async () => {
    syncServer.seed('goals_profile', [goalsProfileRow(true)]);
    const user = userEvent.setup();
    const app = renderApp('/');

    await user.click(await moduleTile('Цели'));

    expect(app.location()).toBe('/goals');
    await hubShown();
  });
});

describe('The hub /goals', () => {
  it('offers to turn Goals on while the switch is off, and «Включить» turns it on and shows the hub', async () => {
    syncServer.seed('goals_profile', [goalsProfileRow(false)]);
    const { received } = goalsSwitchServer();
    const user = userEvent.setup();
    const app = renderApp('/');

    await user.click(await moduleTile('Цели'));

    expect(app.location()).toBe('/goals');
    expect(await screen.findByRole('heading', { level: 1, name: TITLE })).toBeInTheDocument();
    // Until the first pull brings the switch, the hub says «Загрузка…».
    expect(await screen.findByText(OFFER)).toBeInTheDocument();
    expect(
      within(screen.getByRole('banner')).queryByRole('button', { name: 'Ещё' }),
    ).not.toBeInTheDocument();

    await user.click(screen.getByRole('button', { name: 'Включить' }));

    expect(received).toEqual([{ enabled: true }]);
    await hubShown();
    expect(app.location()).toBe('/goals');
    await app.router.navigate('/settings');
    await waitFor(async () => {
      expect(await goalsSwitch()).toBeChecked();
    });
  });

  it('offers to turn Goals on when the switch was never turned on, once the first sync has come', async () => {
    syncServer.seed('list', [listRow(1, 'Дом', 'TODO')]);

    const app = renderApp('/goals');

    expect(await screen.findByText(OFFER)).toBeInTheDocument();
    expect(app.location()).toBe('/goals');
  });

  it('says turning it on needs the internet, offline, and stays on the offer', async () => {
    syncServer.seed('goals_profile', [goalsProfileRow(false)]);
    goalsSwitchServer();
    const user = userEvent.setup();
    renderApp('/goals');
    await screen.findByText(OFFER);

    network.goOffline();
    await user.click(screen.getByRole('button', { name: 'Включить' }));

    expect(await screen.findByText(NEEDS_INTERNET)).toBeInTheDocument();
    expect(screen.getByText(OFFER)).toBeInTheDocument();
  });

  it('opened by its address before the device first synced, waits for the sync', async () => {
    syncServer.seed('goals_profile', [goalsProfileRow(true)]);
    const release = syncServer.holdPulls();

    const app = renderApp('/goals');

    // The hub says «Загрузка…» while the first pull is under way, then shows the row it brings.
    await waitFor(() => {
      expect(syncServer.pulls).toHaveLength(1);
    });
    expect(app.location()).toBe('/goals');
    expect(screen.getByText('Загрузка…')).toBeInTheDocument();
    release();
    await waitFor(() => {
      expect(screen.queryByText('Загрузка…')).not.toBeInTheDocument();
    });
    expect(app.location()).toBe('/goals');
    expect(screen.getByRole('heading', { level: 1, name: TITLE })).toBeInTheDocument();
  });

  it('shows the offer when the switch is turned off on another device', async () => {
    syncServer.seed('goals_profile', [goalsProfileRow(true)]);
    const app = renderApp('/goals');
    await hubShown();
    const sse = await liveUpdates();

    syncServer.change('goals_profile', goalsProfileRow(true).id, { enabled: false });
    announce(sse);

    expect(await screen.findByText(OFFER)).toBeInTheDocument();
    expect(app.location()).toBe('/goals');
  });
});

describe("Turning Goals off from the hub's «⋯» (spec #222, ticket #224)", () => {
  const TURN_OFF = 'Выключить цели';
  const QUESTION = 'Выключить цели и сферы?';
  const MESSAGE = 'Цели, привычки и итоги скроются, но не удалятся. Включить снова можно здесь же.';

  it('has «Сферы», «Все итоги» and «Выключить цели», in that order', async () => {
    syncServer.seed('goals_profile', [goalsProfileRow(true)]);
    const user = userEvent.setup();
    renderApp('/goals');
    await hubShown();

    await openMoreMenu(user);

    expect(screen.getAllByRole('menuitem').map((item) => item.textContent)).toEqual([
      'Сферы',
      'Все итоги',
      TURN_OFF,
    ]);
  });

  it('asks first, then turns Goals off and stays on the hub, which offers to turn them on', async () => {
    syncServer.seed('goals_profile', [goalsProfileRow(true)]);
    const { received } = goalsSwitchServer();
    const user = userEvent.setup();
    const app = renderApp('/goals');
    await hubShown();

    await pickFromMoreMenu(user, TURN_OFF);
    const sheet = await screen.findByRole('dialog', { name: QUESTION });
    expect(sheet).toHaveTextContent(MESSAGE);
    await user.click(within(sheet).getByRole('button', { name: 'Выключить' }));

    expect(await screen.findByText(OFFER)).toBeInTheDocument();
    expect(received).toEqual([{ enabled: false }]);
    expect(app.location()).toBe('/goals');

    await user.click(screen.getByRole('button', { name: 'Включить' }));
    await hubShown();
  });

  it('changes nothing on «Отменить»', async () => {
    syncServer.seed('goals_profile', [goalsProfileRow(true)]);
    const { received } = goalsSwitchServer();
    const user = userEvent.setup();
    renderApp('/goals');
    await hubShown();

    await pickFromMoreMenu(user, TURN_OFF);
    await user.click(
      within(await screen.findByRole('dialog', { name: QUESTION })).getByRole('button', {
        name: 'Отменить',
      }),
    );

    await waitFor(() => {
      expect(screen.queryByRole('dialog')).not.toBeInTheDocument();
    });
    expect(received).toEqual([]);
    await hubShown();
  });

  it('with the server unreachable, keeps Goals on and says turning them off needs the internet', async () => {
    syncServer.seed('goals_profile', [goalsProfileRow(true)]);
    server.use(http.put('/api/goals/switch', () => HttpResponse.error()));
    const user = userEvent.setup();
    renderApp('/goals');
    await hubShown();

    await pickFromMoreMenu(user, TURN_OFF);
    await user.click(
      within(await screen.findByRole('dialog', { name: QUESTION })).getByRole('button', {
        name: 'Выключить',
      }),
    );

    expect(await screen.findByRole('alert')).toHaveTextContent(
      'Нужен интернет, чтобы выключить цели',
    );
    await hubShown();
  });

  it('with no connection, keeps Goals on and says turning them off needs the internet', async () => {
    syncServer.seed('goals_profile', [goalsProfileRow(true)]);
    const { received } = goalsSwitchServer();
    const user = userEvent.setup();
    renderApp('/goals');
    await hubShown();

    network.goOffline();
    await pickFromMoreMenu(user, TURN_OFF);
    await user.click(
      within(await screen.findByRole('dialog', { name: QUESTION })).getByRole('button', {
        name: 'Выключить',
      }),
    );

    expect(await screen.findByRole('alert')).toHaveTextContent(
      'Нужен интернет, чтобы выключить цели',
    );
    expect(received).toEqual([]);
    await hubShown();
  });
});

describe('The store upgrade that adds the Goals switch', () => {
  it('keeps a change still waiting in the store of the app version before it', async () => {
    const chores = {
      id: '11570000-0000-4000-8000-000000000001',
      name: 'Дом',
      kind: 'TODO',
      visibility: 'SHARED',
    };
    // The store as the app before «Цели и сферы» created it (schema version 9), with a List
    // renamed offline and not sent yet.
    await upgradeStoreFrom(9, async (older) => {
      await older.table('list').put({ ...chores, name: 'Дача' });
      await older
        .table('outbox')
        .add({ table: 'list', id: chores.id, op: 'upsert', fields: { name: 'Дача' } });
    });
    syncServer.seed('list', [chores]);
    syncServer.seed('goals_profile', [goalsProfileRow(true)]);

    const app = renderApp('/');

    await waitFor(() => {
      expect(syncServer.row('list', chores.id)).toMatchObject({ name: 'Дача' });
    });
    // The upgraded store has the new table: the pull brings the switch, so the hub opens.
    await app.router.navigate('/goals');
    await hubShown();
  });
});
