import { screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { http, HttpResponse } from 'msw';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { anna, boris, invitesHandler, membersHandler, sessionHandler } from '@/test/fixtures';
import { backLink } from '@/test/navBar';
import { network } from '@/test/network';
import { renderApp } from '@/test/renderApp';
import { sectionName } from '@/test/sections';
import { server } from '@/test/server';
import type { ListedAnnouncement } from './announcementsApi';
import { ANNOUNCEMENT_LIST_PATH } from './announcementListPaths';

// «Что нового», the Announcement list (spec #219 "Web client", ticket #220): every Announcement the
// installation has, by the day it arrived, newest day first; a tap on one with a `url` opens it.

const TITLE = 'Что нового';
const EMPTY = 'Пока ничего нового';
const OFFLINE = 'Нужен интернет, чтобы показать, что нового';
const LOAD_ERROR = 'Что-то пошло не так. Попробуйте ещё раз.';

// 21 December 2026, 12:00 in Moscow, where every test runs.
const NOW = new Date('2026-12-21T09:00:00Z');

function announcement(
  arrivedAt: string,
  title: string,
  body: string,
  url?: string,
): ListedAnnouncement {
  return { id: crypto.randomUUID(), title, body, arrivedAt, ...(url !== undefined && { url }) };
}

const avatars = announcement(
  '2025-03-08T07:00:00Z',
  'Аватары детей',
  'Выберите каждому ребёнку аватар в Настройках, в разделе «Дети».',
  '/settings',
);
// 01:30 on 21 December in Moscow, still 20 December in UTC.
const lists = announcement(
  '2026-12-20T22:30:00Z',
  'Списки разложены по видам',
  'На главной теперь отдельно покупки, TODO и желания. Значок с людьми — общий список, замок — личный.',
);
const ideas = announcement(
  '2026-12-21T06:00:00Z',
  'Идеи',
  'Предлагайте, что улучшить в приложении.',
  '/ideas',
);
const goals = announcement(
  '2026-12-01T06:00:00Z',
  'Цели и сферы',
  'Ставьте цели и подводите итоги месяца.',
  '/goals',
);

function announced(...entries: ListedAnnouncement[]) {
  server.use(http.get('/api/announcements', () => HttpResponse.json(entries)));
}

beforeEach(() => {
  vi.useFakeTimers({ toFake: ['Date'], now: NOW });
  server.use(sessionHandler({ bootstrapRequired: false, member: anna }).handler);
  server.use(membersHandler([anna, boris]), invitesHandler([]));
});
afterEach(() => {
  vi.useRealTimers();
});

/**
 * Each group of the screen: its header and the titles of `shown` it holds, in screen order (rows
 * have no role of their own).
 */
async function groups(
  ...shown: ListedAnnouncement[]
): Promise<{ day: string; titles: string[] }[]> {
  const page = await screen.findByRole('main');
  await within(page).findByText(shown[0]?.title ?? '');
  return within(page)
    .getAllByRole('region')
    .map((region) => {
      const text = region.textContent;
      return {
        day: sectionName(region) ?? '',
        titles: shown
          .map(({ title }) => title)
          .filter((title) => text.includes(title))
          .sort((a, b) => text.indexOf(a) - text.indexOf(b)),
      };
    });
}

describe('«Что нового»', () => {
  it('groups the Announcements by the local day they arrived, newest day first, the API’s order within a day', async () => {
    announced(avatars, goals, ideas, lists);
    renderApp(ANNOUNCEMENT_LIST_PATH);

    expect(await screen.findByRole('heading', { name: TITLE, level: 1 })).toBeInTheDocument();
    expect(await groups(avatars, goals, ideas, lists)).toEqual([
      { day: '21 декабря', titles: ['Идеи', 'Списки разложены по видам'] },
      { day: '1 декабря', titles: ['Цели и сферы'] },
      { day: '8 марта 2025', titles: ['Аватары детей'] },
    ]);
  });

  it('shows each Announcement’s title and its whole text', async () => {
    announced(lists);
    renderApp(ANNOUNCEMENT_LIST_PATH);

    expect(await screen.findByText('Списки разложены по видам')).toBeInTheDocument();
    expect(
      screen.getByText(
        'На главной теперь отдельно покупки, TODO и желания. Значок с людьми — общий список, замок — личный.',
      ),
    ).toBeInTheDocument();
  });

  it('opens the screen an Announcement names', async () => {
    announced(ideas);
    const { location } = renderApp(ANNOUNCEMENT_LIST_PATH);

    await userEvent.click(await screen.findByRole('link', { name: /Идеи/ }));

    await waitFor(() => {
      expect(location()).toBe('/ideas');
    });
  });

  it('shows an Announcement that names no screen, not as a link', async () => {
    announced(lists, ideas);
    renderApp(ANNOUNCEMENT_LIST_PATH);

    expect(await screen.findByText('Списки разложены по видам')).toBeInTheDocument();
    expect(screen.queryByRole('link', { name: /Списки разложены/ })).not.toBeInTheDocument();
    expect(screen.getByRole('link', { name: /Идеи/ })).toBeInTheDocument();
  });

  it('says so when there is nothing yet', async () => {
    announced();
    renderApp(ANNOUNCEMENT_LIST_PATH);

    expect(await screen.findByText(EMPTY)).toBeInTheDocument();
  });

  it('needs the internet', async () => {
    announced(ideas);
    // Online at start, offline by the time the Member opens the list.
    const { router } = renderApp('/');
    await screen.findByRole('heading', { name: 'Семья', level: 1 });
    network.goOffline();
    await router.navigate(ANNOUNCEMENT_LIST_PATH);

    expect(await screen.findByText(OFFLINE)).toBeInTheDocument();
    expect(screen.queryByText('Идеи')).not.toBeInTheDocument();
  });

  it('shows the usual load error when the server fails', async () => {
    server.use(
      http.get('/api/announcements', () =>
        HttpResponse.json({ code: 'internal.error', params: {} }, { status: 500 }),
      ),
    );
    renderApp(ANNOUNCEMENT_LIST_PATH);

    expect(await screen.findByText(LOAD_ERROR)).toBeInTheDocument();
    announced(ideas);
    await userEvent.click(screen.getByRole('button', { name: 'Повторить' }));
    expect(await screen.findByRole('link', { name: /Идеи/ })).toBeInTheDocument();
  });

  it('goes back to Home', async () => {
    announced(ideas);
    const { location } = renderApp(ANNOUNCEMENT_LIST_PATH);

    await screen.findByRole('heading', { name: TITLE, level: 1 });
    expect(backLink()).toHaveAccessibleName('Семья');
    await userEvent.click(backLink());

    await waitFor(() => {
      expect(location()).toBe('/');
    });
  });
});

describe('«Что нового» in Settings', () => {
  it('is a row just above «Выйти» that opens the list', async () => {
    announced(ideas);
    const { location } = renderApp('/settings');

    const row = await screen.findByRole('link', { name: TITLE });
    const logout = screen.getByRole('button', { name: 'Выйти' });
    const appearance = screen.getByRole('region', { name: 'Оформление' });
    expect(appearance.compareDocumentPosition(row) & Node.DOCUMENT_POSITION_FOLLOWING).toBeTruthy();
    expect(row.compareDocumentPosition(logout) & Node.DOCUMENT_POSITION_FOLLOWING).toBeTruthy();
    expect(row.closest('section')).not.toBe(logout.closest('section'));

    await userEvent.click(row);

    expect(await screen.findByRole('heading', { name: TITLE, level: 1 })).toBeInTheDocument();
    expect(location()).toBe(ANNOUNCEMENT_LIST_PATH);
  });
});
