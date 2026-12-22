import { screen, within } from '@testing-library/react';
import { listIconOf, visibilityBadgeOf } from './listIcon';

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

/**
 * Each row of Home «Закреплённые», top to bottom, as «icon+badge · text»: the List icon's picture
 * and colour (`listIconOf`), its Visibility badge (`visibilityBadgeOf`), then the text: the name,
 * the Visibility VoiceOver reads («, Общий») and the count of open Items.
 */
export async function pinnedRows(): Promise<string[]> {
  return within(await pinnedSection())
    .queryAllByRole('link')
    .map((row) => `${listIconOf(row)}+${visibilityBadgeOf(row)} · ${row.textContent}`);
}

/** The tiles' labels in Home «Разделы», in order, once it shows. */
export async function moduleLabels(): Promise<(string | null)[]> {
  return (await moduleTiles()).map((tile) => tile.textContent);
}
