import { screen, waitFor, within } from '@testing-library/react';
import type { UserEvent } from '@testing-library/user-event';

/** The back link in the nav bar of the screen on show: the bar's first link. */
export function backLink(): HTMLElement {
  const [link] = within(screen.getByRole('banner')).getAllByRole('link');
  if (link === undefined) throw new Error('no back link');
  return link;
}

/** The large title `name` of a screen, once that screen is on show. */
export function findTitle(name: string): Promise<HTMLElement> {
  return screen.findByRole('heading', { level: 1, name });
}

/** The button named `name` in the nav bar of the screen on show. */
export function navBarButton(name: string): HTMLElement {
  return within(screen.getByRole('banner')).getByRole('button', { name });
}

/**
 * The button named `name` in the nav bar of the screen on show, once it is there: the bar is looked
 * for each time, as one of a screen still loading gives way to another.
 */
export async function findNavBarButton(name: string): Promise<HTMLElement> {
  return waitFor(() => navBarButton(name));
}

/** Opens the nav bar's menu named `menu` («Ещё» for «⋯», «Добавить» for «+»), leaving it open. */
export async function openNavMenu(user: UserEvent, menu: string): Promise<void> {
  await user.click(await findNavBarButton(menu));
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
