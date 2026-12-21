import { screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { http, HttpResponse } from 'msw';
import { afterEach, beforeEach, describe, expect, it } from 'vitest';
import { anna, boris, invitesHandler, membersHandler, sessionHandler } from '@/test/fixtures';
import { network } from '@/test/network';
import { renderApp } from '@/test/renderApp';
import { server } from '@/test/server';

// The Developer switch «Разработчик» (spec #189, ticket #195), in the «Идеи» group of Settings
// «Уведомления» since spec #222; Settings no longer offers «Предложить идею».

const ABOUT =
  'Разработчику приходят уведомления о новых идеях. Больше в приложении ничего не меняется.';
const NEEDS_INTERNET = 'Нужен интернет, чтобы включить';

function loggedInAs(member: typeof anna) {
  server.use(sessionHandler({ bootstrapRequired: false, member }).handler);
  server.use(membersHandler([member, boris]), invitesHandler([]));
}

/** `PATCH /api/members/me` answering like the server; `received` lists the bodies. */
function profileSaves() {
  const received: unknown[] = [];
  server.use(
    http.patch('/api/members/me', async ({ request }) => {
      const body = (await request.json()) as object;
      received.push(body);
      return HttpResponse.json({ ...anna, ...body });
    }),
  );
  return received;
}

async function section() {
  return screen.findByRole('region', { name: 'Идеи' });
}

async function developerSwitch() {
  return within(await section()).findByRole('switch', { name: 'Разработчик' });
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

describe('Settings «Уведомления» «Идеи»', () => {
  it('comes after «Уведомления» with only «Разработчик», the switch off, with its footer', async () => {
    loggedInAs(anna);

    renderApp('/settings/notifications');

    const toggle = await developerSwitch();
    expect(toggle).not.toBeChecked();
    expect(toggle).toHaveAccessibleDescription(expect.stringContaining(ABOUT));
    expect(sectionAfter('Уведомления')).toBe(await section());
    expect(within(await section()).getByRole('heading', { name: 'Идеи' })).toBeInTheDocument();
    expect(within(await section()).getAllByRole('switch')).toEqual([toggle]);
    expect(
      within(await section()).queryByRole('button', { name: 'Предложить идею' }),
    ).not.toBeInTheDocument();
  });

  it('is not on Settings itself, which has no «Предложить идею», but on «Уведомления»', async () => {
    loggedInAs(anna);
    const user = userEvent.setup();
    const app = renderApp('/settings');

    await screen.findByRole('heading', { name: 'Настройки', level: 1 });
    expect(screen.queryByRole('button', { name: 'Предложить идею' })).not.toBeInTheDocument();
    expect(screen.queryByRole('link', { name: 'Предложить идею' })).not.toBeInTheDocument();
    expect(screen.queryByRole('switch', { name: 'Разработчик' })).not.toBeInTheDocument();

    await user.click(screen.getByRole('link', { name: /^Уведомления/ }));

    expect(await developerSwitch()).toBeInTheDocument();
    expect(app.location()).toBe('/settings/notifications');
  });

  it('shows the switch on when the Member turned it on', async () => {
    loggedInAs({ ...anna, developer: true });

    renderApp('/settings/notifications');

    expect(await developerSwitch()).toBeChecked();
  });
});

describe('The «Разработчик» switch', () => {
  it('saves at once when turned on, then off', async () => {
    loggedInAs(anna);
    const received = profileSaves();
    const user = userEvent.setup();
    renderApp('/settings/notifications');

    await user.click(await developerSwitch());

    await waitFor(() => {
      expect(received).toEqual([{ developer: true }]);
    });
    await waitFor(async () => {
      expect(await developerSwitch()).toBeChecked();
    });

    await user.click(await developerSwitch());

    await waitFor(() => {
      expect(received).toEqual([{ developer: true }, { developer: false }]);
    });
    await waitFor(async () => {
      expect(await developerSwitch()).not.toBeChecked();
    });
  });

  it('stays off offline and says it needs the internet', async () => {
    loggedInAs(anna);
    const received = profileSaves();
    const user = userEvent.setup();
    renderApp('/settings/notifications');
    const toggle = await developerSwitch();

    network.goOffline();
    await user.click(toggle);

    expect(await within(await section()).findByText(NEEDS_INTERNET)).toBeInTheDocument();
    expect(await developerSwitch()).not.toBeChecked();
    expect(received).toEqual([]);
  });
});
