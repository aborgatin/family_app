import { screen } from '@testing-library/react';

/**
 * A section's name: its `aria-label`, or the text of the header it is labelled by (a
 * `GroupedSection` with a `header`).
 */
export function sectionName(region: HTMLElement): string | undefined {
  const labelledBy = region.getAttribute('aria-labelledby');
  return (
    region.getAttribute('aria-label') ??
    (labelledBy === null ? undefined : document.getElementById(labelledBy)?.textContent)
  );
}

/** The names of the sections on show, top to bottom (`undefined` for an unnamed one). */
export function sectionNames(): (string | undefined)[] {
  return screen.getAllByRole('region').map(sectionName);
}
