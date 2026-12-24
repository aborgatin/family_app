import { screen, waitFor, within } from '@testing-library/react';
import type { UserEvent } from '@testing-library/user-event';
import { expect } from 'vitest';
import { listIconOf, visibilityBadgeOf } from './listIcon';
import { pickFromMoreMenu } from './navBar';

/** Home «Разделы»: its tiles (`li`s), in order, once it shows. */
export async function moduleTiles(): Promise<HTMLElement[]> {
  const section = await screen.findByRole('region', { name: 'Разделы' });
  return within(within(section).getByRole('list', { name: 'Разделы' })).getAllByRole('listitem');
}

/** The link of a live tile in Home «Разделы», by its accessible name. */
export async function moduleTile(name: string | RegExp): Promise<HTMLElement> {
  const section = await screen.findByRole('region', { name: 'Разделы' });
  return within(section).findByRole('link', { name });
}

/** Home «Закреплённые», once it shows. */
export function pinnedSection(): Promise<HTMLElement> {
  return screen.findByRole('region', { name: 'Закреплённые' });
}

/** The rows of Home «Закреплённые»: its links but «Все списки» in the header. */
export async function pinnedLinks(): Promise<HTMLElement[]> {
  return within(await pinnedSection())
    .queryAllByRole('link')
    .filter((link) => link.getAttribute('aria-label') !== 'Все списки');
}

/**
 * Each row of Home «Закреплённые», top to bottom, as «icon+badge · text»: the List icon's picture
 * and colour (`listIconOf`), its Visibility badge (`visibilityBadgeOf`), then the text: the name,
 * the Visibility VoiceOver reads («, Общий») and the count of open Items.
 */
export async function pinnedRows(): Promise<string[]> {
  return (await pinnedLinks()).map(
    (row) => `${listIconOf(row)}+${visibilityBadgeOf(row)} · ${row.textContent}`,
  );
}

/**
 * Opens the List `name` from Home «Закреплённые» and picks «Удалить» from its «⋯»: the dialog that
 * asks.
 */
export async function askToDeleteFromHome(user: UserEvent, name: string): Promise<HTMLElement> {
  await user.click(
    await within(await pinnedSection()).findByRole('link', { name: new RegExp(name) }),
  );
  await screen.findByRole('heading', { level: 1, name });
  await pickFromMoreMenu(user, 'Удалить');
  return screen.findByRole('dialog');
}

/** The tiles' labels in Home «Разделы», in order, once it shows. */
export async function moduleLabels(): Promise<(string | null)[]> {
  return (await moduleTiles()).map((tile) => tile.textContent);
}

/** Waits until Home shows exactly these blocks, by their headers, top to bottom, «Дети» included. */
export async function expectHomeBlocks(headers: string[]): Promise<void> {
  await waitFor(() => {
    expect(
      screen.queryAllByRole('heading', { level: 2 }).map((header) => header.textContent),
    ).toEqual(headers);
  });
}

/** Home «Сегодня», or `null` while it isn't there. */
export function todaySection(): HTMLElement | null {
  return screen.queryByRole('region', { name: 'Сегодня' });
}

/**
 * Each row of Home «Сегодня», top to bottom (none without the section): «○ » open or «● » ticked
 * for a row with a Done toggle, then the row's text, title and caption run together, with a «!»
 * before what is red (overdue).
 */
export function todayRows(): string[] {
  const section = todaySection();
  if (section === null) return [];
  const rows: string[] = [];
  let mark = '';
  for (const control of section.querySelectorAll('[role="checkbox"], a, button')) {
    if (control.getAttribute('role') === 'checkbox') {
      mark = control.getAttribute('aria-checked') === 'true' ? '● ' : '○ ';
      continue;
    }
    const row = control.cloneNode(true) as Element;
    for (const red of row.querySelectorAll('[data-tone="destructive"]')) red.prepend('!');
    rows.push(mark + row.textContent);
    mark = '';
  }
  return rows;
}

/** Waits until «Сегодня» has exactly these rows (`todayRows`). */
export async function expectToday(rows: string[]): Promise<void> {
  await waitFor(() => {
    expect(todayRows()).toEqual(rows);
  });
}

/** Presses the Done toggle of the todo item `text` in «Сегодня», once it shows. */
export async function tickToday(user: UserEvent, text: string): Promise<void> {
  await user.click(await screen.findByRole('checkbox', { name: `Выполнено «${text}»` }));
}

/** Leaves Home for «Списки» and comes back: a tap on its tile, then on the back button. */
export async function leaveHomeAndReturn(user: UserEvent): Promise<void> {
  await user.click(await moduleTile('Списки'));
  await screen.findByRole('heading', { level: 1, name: 'Списки' });
  await user.click(screen.getByRole('link', { name: 'Семья' }));
}

/** Expects no «Сегодня» once the first pull has come: the List `pinned` shows in «Закреплённые». */
export async function expectNoToday(pinned: string): Promise<void> {
  await within(await pinnedSection()).findByRole('link', { name: new RegExp(pinned) });
  await waitFor(() => {
    expect(todaySection()).toBeNull();
  });
}

/** The rows of the list `name` («Блоки», «Разделы») on «Главный экран», in order, each «name on» or «name off». */
export async function homeChoiceRows(name: string): Promise<string[]> {
  await screen.findByRole('heading', { level: 1, name: 'Главный экран' });
  const list = await screen.findByRole('list', { name });
  return within(list)
    .getAllByRole('listitem')
    .map((row) => {
      const handle = within(row).getByRole('button').getAttribute('aria-label') ?? '';
      const { checked } = within(row).getByRole<HTMLInputElement>('switch');
      return `${/«(.*)»/.exec(handle)?.[1] ?? ''} ${checked ? 'on' : 'off'}`;
    });
}

/** The switch of a Home block or a Module on «Главный экран», by its name, once it shows. */
export function homeChoiceSwitch(name: string): Promise<HTMLElement> {
  return screen.findByRole('switch', { name });
}
