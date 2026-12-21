import { screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { afterEach, beforeEach, describe, expect, it } from 'vitest';
import { anna, boris, invitesHandler, membersHandler, sessionHandler } from '@/test/fixtures';
import { network } from '@/test/network';
import { profileSaves } from '@/test/profile';
import { renderApp } from '@/test/renderApp';
import { server } from '@/test/server';

// The New Ideas switch «Новые идеи» (spec #189, ticket #195, once «Разработчик»; renamed by spec
// #222, ticket #225): its own group under the Notifications switch on Settings «Уведомления»,
// unavailable while Notifications are off.

const TITLE = 'Новые идеи';
const ABOUT = 'Приходит уведомление о каждой новой идее другого взрослого.';
const NEEDS_NOTIFICATIONS = 'Работает, когда включены уведомления.';
const NEEDS_INTERNET = 'Нужен интернет, чтобы включить';

/** Анна with her Notifications switch on. */
const annaNotified = { ...anna, notificationsEnabled: true };
/** Анна with her Notifications switch off (as `anna` is) and «Новые идеи» on. */
const annaUnnotified = { ...anna, developer: true };

function loggedInAs(member: typeof anna) {
  server.use(sessionHandler({ bootstrapRequired: false, member }).handler);
  server.use(membersHandler([member, boris]), invitesHandler([]));
}

async function section() {
  return screen.findByRole('region', { name: TITLE });
}

async function newIdeasSwitch() {
  return within(await section()).findByRole('switch', { name: TITLE });
}

/** The section right after the one named `name`. */
function sectionAfter(name: string) {
  const regions = screen.getAllByRole('region');
  return regions[regions.indexOf(screen.getByRole('region', { name })) + 1];
}

beforeEach(() => {
  document.cookie = 'XSRF-TOKEN=token-from-server';
});
afterEach(() => {
  document.cookie = 'XSRF-TOKEN=; expires=Thu, 01 Jan 1970 00:00:00 GMT';
});

describe('Settings «Уведомления» «Новые идеи»', () => {
  it('comes right after «Уведомления», off, with its hint', async () => {
    loggedInAs(annaNotified);

    renderApp('/settings/notifications');

    const toggle = await newIdeasSwitch();
    expect(toggle).not.toBeChecked();
    expect(toggle).toBeEnabled();
    expect(toggle).toHaveAccessibleDescription(ABOUT);
    expect(sectionAfter('Уведомления')).toBe(await section());
    expect(within(await section()).getAllByRole('switch')).toEqual([toggle]);
    expect(screen.queryByText('Разработчик')).not.toBeInTheDocument();
  });

  it('is not on Settings itself, which has no «Предложить идею», but on «Уведомления»', async () => {
    loggedInAs(annaNotified);
    const user = userEvent.setup();
    const app = renderApp('/settings');

    await screen.findByRole('heading', { name: 'Настройки', level: 1 });
    expect(screen.queryByRole('button', { name: 'Предложить идею' })).not.toBeInTheDocument();
    expect(screen.queryByRole('link', { name: 'Предложить идею' })).not.toBeInTheDocument();
    expect(screen.queryByRole('switch', { name: TITLE })).not.toBeInTheDocument();

    await user.click(screen.getByRole('link', { name: /^Уведомления/ }));

    expect(await newIdeasSwitch()).toBeInTheDocument();
    expect(app.location()).toBe('/settings/notifications');
  });

  it('shows the switch on for a Member who had it on under its old name', async () => {
    loggedInAs({ ...annaNotified, developer: true });

    renderApp('/settings/notifications');

    expect(await newIdeasSwitch()).toBeChecked();
  });

  it('is unavailable while Notifications are off, keeping its position, and says why', async () => {
    loggedInAs(annaUnnotified);

    renderApp('/settings/notifications');

    const toggle = await newIdeasSwitch();
    expect(toggle).toBeDisabled();
    expect(toggle).toBeChecked();
    expect(toggle).toHaveAccessibleDescription(NEEDS_NOTIFICATIONS);
  });

  it('becomes available at once, in its position, when Notifications are turned on', async () => {
    loggedInAs(annaUnnotified);
    profileSaves(annaUnnotified);
    const user = userEvent.setup();
    renderApp('/settings/notifications');
    expect(await newIdeasSwitch()).toBeDisabled();

    await user.click(
      within(screen.getByRole('region', { name: 'Уведомления' })).getByRole('switch', {
        name: 'Уведомления',
      }),
    );

    await waitFor(async () => {
      expect(await newIdeasSwitch()).toBeEnabled();
    });
    expect(await newIdeasSwitch()).toBeChecked();
    expect(await newIdeasSwitch()).toHaveAccessibleDescription(ABOUT);
  });

  it('stays off when Notifications are turned on, for a Member who never turned it on', async () => {
    loggedInAs(anna);
    const received = profileSaves(anna);
    const user = userEvent.setup();
    renderApp('/settings/notifications');
    expect(await newIdeasSwitch()).toBeDisabled();

    await user.click(
      within(screen.getByRole('region', { name: 'Уведомления' })).getByRole('switch', {
        name: 'Уведомления',
      }),
    );

    await waitFor(async () => {
      expect(await newIdeasSwitch()).toBeEnabled();
    });
    expect(await newIdeasSwitch()).not.toBeChecked();
    expect(received).toEqual([{ notificationsEnabled: true }]);
  });
});

describe('The «Новые идеи» switch', () => {
  it('saves at once when turned on, then off', async () => {
    loggedInAs(annaNotified);
    const received = profileSaves(annaNotified);
    const user = userEvent.setup();
    renderApp('/settings/notifications');

    await user.click(await newIdeasSwitch());

    await waitFor(() => {
      expect(received).toEqual([{ developer: true }]);
    });
    await waitFor(async () => {
      expect(await newIdeasSwitch()).toBeChecked();
    });

    await user.click(await newIdeasSwitch());

    await waitFor(() => {
      expect(received).toEqual([{ developer: true }, { developer: false }]);
    });
    await waitFor(async () => {
      expect(await newIdeasSwitch()).not.toBeChecked();
    });
  });

  it('stays off offline and says it needs the internet instead of its hint', async () => {
    loggedInAs(annaNotified);
    const received = profileSaves(annaNotified);
    const user = userEvent.setup();
    renderApp('/settings/notifications');
    const toggle = await newIdeasSwitch();

    network.goOffline();
    await user.click(toggle);

    expect(await within(await section()).findByText(NEEDS_INTERNET)).toBeInTheDocument();
    expect(within(await section()).queryByText(ABOUT)).not.toBeInTheDocument();
    expect(await newIdeasSwitch()).not.toBeChecked();
    expect(received).toEqual([]);
  });
});
