import { useId, type ReactNode } from 'react';

interface GridSectionProps {
  /** Already translated; shown in small capitals above the grid, and names it (a region, a list). */
  header: string;
  /** The grid's classes: its columns and gaps, and its background. */
  className: string;
  /** The grid's `li`s. */
  children: ReactNode;
  /** After the list, inside the section. */
  after?: ReactNode;
}

/** A `CardGrid`'s or `TileGrid`'s frame: a region headed like a `GroupedSection`, holding a list. */
export function GridSection({ header, className, children, after }: GridSectionProps) {
  const headerId = useId();
  return (
    <section aria-labelledby={headerId}>
      <h2 id={headerId} className="px-4 pb-1.5 text-footnote text-secondary-label uppercase">
        {header}
      </h2>
      <ul
        // Safari drops the list role of a list without markers.
        role="list"
        aria-labelledby={headerId}
        className={className}
      >
        {children}
      </ul>
      {after}
    </section>
  );
}
