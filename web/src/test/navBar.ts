import { screen, within } from '@testing-library/react';

/** The back link in the nav bar of the screen on show: the bar's first link. */
export function backLink(): HTMLElement {
  const [link] = within(screen.getByRole('banner')).getAllByRole('link');
  if (link === undefined) throw new Error('no back link');
  return link;
}

/** Opens the nav bar's «⋯» («Ещё») and picks `entry` from its menu. */
export async function pickFromMoreMenu(
  user: { click: (element: Element) => Promise<void> },
  entry: string,
): Promise<void> {
  await user.click(await within(screen.getByRole('banner')).findByRole('button', { name: 'Ещё' }));
  await user.click(await screen.findByRole('menuitem', { name: entry }));
}
