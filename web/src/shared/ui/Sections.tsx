import type { ReactNode } from 'react';

/** Sections one under another, also inside a `TabContent`. */
export const SECTIONS_COLUMN = 'flex flex-col gap-8 pointer-fine:gap-6';

/**
 * A page built of `GroupedSection`s, one under the other: 32px apart on touch, 24px with a fine
 * pointer, as in the iPhone Settings app.
 */
export function Sections({ children }: { children: ReactNode }) {
  return <div className={`${SECTIONS_COLUMN} pt-3`}>{children}</div>;
}
