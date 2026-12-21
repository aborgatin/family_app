import { screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { afterEach, beforeEach, describe, expect, it } from 'vitest';
import { FakeEventSource, liveUpdates } from '@/test/eventSource';
import {
  anna,
  boris,
  invitesHandler,
  listRow,
  pinRow,
  membersHandler,
  sessionHandler,
} from '@/test/fixtures';
import { goalsProfileRow, goalsSwitchServer } from '@/test/goals';
import { network } from '@/test/network';
import { upgradeStoreFrom } from '@/test/olderStore';
import { renderApp } from '@/test/renderApp';
import { server } from '@/test/server';
import { syncServer } from '@/test/syncServer';

// «Цели и сферы» (spec #151, ticket #154): the Goals switch in Settings, the row on Home while it
// is on, and the hub it opens.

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

describe('Home «Цели и сферы»', () => {
  it('is not there while the switch was never turned on', async () => {
    syncServer.seed('list', [listRow(1, 'Дом', 'TODO')]);
    syncServer.seed('pin', [pinRow(1, listRow(1, 'Дом', 'TODO').id)]);

    renderApp('/');

    // The first pull has come: its pinned List is on Home.
    await screen.findByRole('link', { name: /Дом/ });
    expect(screen.queryByRole('link', { name: TITLE })).not.toBeInTheDocument();
  });

  it('is not there while the switch is off', async () => {
    syncServer.seed('goals_profile', [goalsProfileRow(false)]);
    syncServer.seed('list', [listRow(1, 'Дом', 'TODO')]);
    syncServer.seed('pin', [pinRow(1, listRow(1, 'Дом', 'TODO').id)]);

    renderApp('/');

    await screen.findByRole('link', { name: /Дом/ });
    expect(screen.queryByRole('link', { name: TITLE })).not.toBeInTheDocument();
  });

  it('is a row after «Медкарта» while the switch is on, opening the empty hub', async () => {
    syncServer.seed('goals_profile', [goalsProfileRow(true)]);
    const user = userEvent.setup();
    const app = renderApp('/');

    const row = await screen.findByRole('link', { name: TITLE });
    expect(sectionAfter('Медкарта')).toBe(screen.getByRole('region', { name: TITLE }));
    await user.click(row);

    expect(app.location()).toBe('/goals');
    expect(await screen.findByRole('heading', { level: 1, name: TITLE })).toBeInTheDocument();
    expect(
      within(screen.getByRole('banner')).getByRole('button', { name: 'Ещё' }),
    ).toBeInTheDocument();
  });

  it('appears after turning the switch on in Settings, and goes after turning it off', async () => {
    goalsSwitchServer();
    const user = userEvent.setup();
    const app = renderApp('/settings');

    await user.click(await goalsSwitch());
    await waitFor(async () => {
      expect(await goalsSwitch()).toBeChecked();
    });
    await app.router.navigate('/');
    expect(await screen.findByRole('link', { name: TITLE })).toBeInTheDocument();

    await app.router.navigate('/settings');
    await screen.findByRole('heading', { level: 1, name: 'Настройки' });
    await user.click(await goalsSwitch());
    await waitFor(async () => {
      expect(await goalsSwitch()).not.toBeChecked();
    });
    await app.router.navigate('/');
    await screen.findByRole('region', { name: 'Медкарта' });
    await waitFor(() => {
      expect(screen.queryByRole('link', { name: TITLE })).not.toBeInTheDocument();
    });
  });

  it('appears on another device of the Member after its next sync', async () => {
    renderApp('/');
    await screen.findByRole('region', { name: 'Медкарта' });
    const sse = await liveUpdates();

    syncServer.seed('goals_profile', [goalsProfileRow(true)]);
    announce(sse);

    expect(await screen.findByRole('link', { name: TITLE })).toBeInTheDocument();
  });
});

describe('The hub /goals', () => {
  it('is not reachable while the switch is off: it goes to Home', async () => {
    syncServer.seed('goals_profile', [goalsProfileRow(false)]);

    const app = renderApp('/goals');

    await waitFor(() => {
      expect(app.location()).toBe('/');
    });
    expect(screen.queryByRole('heading', { level: 1, name: TITLE })).not.toBeInTheDocument();
  });

  it('goes to Home when the switch was never turned on, once the first sync has come', async () => {
    syncServer.seed('list', [listRow(1, 'Дом', 'TODO')]);

    const app = renderApp('/goals');

    await waitFor(() => {
      expect(app.location()).toBe('/');
    });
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

  it('goes to Home when the switch is turned off on another device', async () => {
    syncServer.seed('goals_profile', [goalsProfileRow(true)]);
    const app = renderApp('/goals');
    await screen.findByRole('heading', { level: 1, name: TITLE });
    const sse = await liveUpdates();

    syncServer.change('goals_profile', goalsProfileRow(true).id, { enabled: false });
    announce(sse);

    await waitFor(() => {
      expect(app.location()).toBe('/');
    });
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

    renderApp('/');

    await waitFor(() => {
      expect(syncServer.row('list', chores.id)).toMatchObject({ name: 'Дача' });
    });
    // The upgraded store has the new table: the pull brings the switch.
    expect(await screen.findByRole('link', { name: TITLE })).toBeInTheDocument();
  });
});
