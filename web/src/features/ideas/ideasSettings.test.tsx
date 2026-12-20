import { screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { http, HttpResponse } from 'msw';
import { afterEach, beforeEach, describe, expect, it } from 'vitest';
import { anna, boris, invitesHandler, membersHandler, sessionHandler } from '@/test/fixtures';
import { network } from '@/test/network';
import { renderApp } from '@/test/renderApp';
import { server } from '@/test/server';
import { syncServer } from '@/test/syncServer';

// Settings «Идеи» (spec #189, ticket #195): suggesting an Idea from Settings, and the Developer
// switch «Разработчик».

const ABOUT =
  'Разработчику приходят уведомления о новых идеях. Больше в приложении ничего не меняется.';
const SENT = 'Идея отправлена — она в разделе «Идеи»';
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

describe('Settings «Идеи»', () => {
  it('comes after «Цели и сферы», the switch off, with its footer', async () => {
    loggedInAs(anna);

    renderApp('/settings');

    const toggle = await developerSwitch();
    expect(toggle).not.toBeChecked();
    expect(toggle).toHaveAccessibleDescription(expect.stringContaining(ABOUT));
    expect(sectionAfter('Цели и сферы')).toBe(await section());
    expect(within(await section()).getByRole('heading', { name: 'Идеи' })).toBeInTheDocument();
  });

  it('shows the switch on when the Member turned it on', async () => {
    loggedInAs({ ...anna, developer: true });

    renderApp('/settings');

    expect(await developerSwitch()).toBeChecked();
  });
});

describe('«Предложить идею» in Settings', () => {
  it('opens «Новая идея» over Settings, and after «Отправить» stays there saying where it went', async () => {
    loggedInAs(anna);
    const user = userEvent.setup();
    const app = renderApp('/settings');

    await user.click(within(await section()).getByRole('button', { name: 'Предложить идею' }));
    const sheet = await screen.findByRole('dialog', { name: 'Новая идея' });
    expect(app.location()).toBe('/settings');
    await user.type(within(sheet).getByRole('textbox', { name: 'Коротко' }), 'Тёмная тема');
    await user.click(within(sheet).getByRole('button', { name: 'Отправить' }));

    await waitFor(() => {
      expect(screen.queryByRole('dialog', { name: 'Новая идея' })).not.toBeInTheDocument();
    });
    expect(app.location()).toBe('/settings');
    // Announced: a screen reader hears where the Idea went once the sheet closes.
    expect(await within(await section()).findByRole('status')).toHaveTextContent(SENT);
    expect(within(await section()).getByText(ABOUT)).toBeInTheDocument();
    await waitFor(() => {
      expect(syncServer.operations('idea')).toHaveLength(1);
    });
    expect(syncServer.operations('idea')[0]?.fields).toEqual({
      authorId: anna.id,
      title: 'Тёмная тема',
      status: 'new',
    });
  });

  it('says nothing was sent after «Отмена»', async () => {
    loggedInAs(anna);
    const user = userEvent.setup();
    renderApp('/settings');

    await user.click(within(await section()).getByRole('button', { name: 'Предложить идею' }));
    const sheet = await screen.findByRole('dialog', { name: 'Новая идея' });
    await user.click(within(sheet).getByRole('button', { name: 'Отмена' }));

    await waitFor(() => {
      expect(screen.queryByRole('dialog', { name: 'Новая идея' })).not.toBeInTheDocument();
    });
    expect(within(await section()).queryByText(SENT)).not.toBeInTheDocument();
    expect(within(await section()).queryByRole('status')).not.toBeInTheDocument();
    expect(within(await section()).getByText(ABOUT)).toBeInTheDocument();
  });
});

describe('The «Разработчик» switch', () => {
  it('saves at once when turned on, then off', async () => {
    loggedInAs(anna);
    const received = profileSaves();
    const user = userEvent.setup();
    renderApp('/settings');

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
    renderApp('/settings');
    const toggle = await developerSwitch();

    network.goOffline();
    await user.click(toggle);

    expect(await within(await section()).findByText(NEEDS_INTERNET)).toBeInTheDocument();
    expect(await developerSwitch()).not.toBeChecked();
    expect(received).toEqual([]);
  });
});
