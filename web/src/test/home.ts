import { screen, within } from '@testing-library/react';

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
