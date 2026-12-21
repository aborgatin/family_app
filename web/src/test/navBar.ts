import { screen, within } from '@testing-library/react';

/** The back link in the nav bar of the screen on show: the bar's first link. */
export function backLink(): HTMLElement {
  const [link] = within(screen.getByRole('banner')).getAllByRole('link');
  if (link === undefined) throw new Error('no back link');
  return link;
}
