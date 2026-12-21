import { screen, within } from '@testing-library/react';
import type { UserEvent } from '@testing-library/user-event';

/** The back link in the nav bar of the screen on show: the bar's first link. */
export function backLink(): HTMLElement {
  const [link] = within(screen.getByRole('banner')).getAllByRole('link');
  if (link === undefined) throw new Error('no back link');
  return link;
}

/** Opens the nav bar's menu named `menu` («Ещё» for «⋯», «Добавить» for «+»), leaving it open. */
export async function openNavMenu(user: UserEvent, menu: string): Promise<void> {
  await user.click(
    await within(await screen.findByRole('banner')).findByRole('button', { name: menu }),
  );
}

/** Opens the nav bar's menu named `menu` and picks `entry` from it. */
export async function pickFromNavMenu(user: UserEvent, menu: string, entry: string): Promise<void> {
  await openNavMenu(user, menu);
  await user.click(await screen.findByRole('menuitem', { name: entry }));
}

/** Opens the nav bar's «⋯» («Ещё»), leaving its menu open. */
export async function openMoreMenu(user: UserEvent): Promise<void> {
  await openNavMenu(user, 'Ещё');
}

/** Opens the nav bar's «⋯» («Ещё») and picks `entry` from its menu. */
export async function pickFromMoreMenu(user: UserEvent, entry: string): Promise<void> {
  await pickFromNavMenu(user, 'Ещё', entry);
}
