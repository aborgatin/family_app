/** The picture and colour of the List icon a row shows, «cart/green»; «none» without one. */
export function listIconOf(row: HTMLElement): string {
  const square = row.querySelector<HTMLElement>('[data-icon]');
  return square === null ? 'none' : `${square.dataset.icon ?? ''}/${square.dataset.color ?? ''}`;
}

/** The Visibility badge on the List icon a row shows, «private» or «shared»; «none» without one. */
export function visibilityBadgeOf(row: HTMLElement): string {
  return row.querySelector<HTMLElement>('[data-icon]')?.dataset.badge ?? 'none';
}
