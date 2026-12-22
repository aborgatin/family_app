import { useId, type ReactNode } from 'react';
import { Link } from './Link';

/** A small text link at the right of a grid's header, already translated («Изменить»). */
export interface GridAction {
  label: string;
  to: string;
  /** Goes into the history entry it opens (`openedFrom`). */
  state?: unknown;
}

interface GridSectionProps {
  /** Already translated; shown in small capitals above the grid, and names it (a region, a list). */
  header: string;
  action?: GridAction | undefined;
  /** The grid's classes: its columns and gaps, and its background. */
  className: string;
  /** The grid's `li`s. */
  children: ReactNode;
  /** After the list, inside the section. */
  after?: ReactNode;
}

/** A `CardGrid`'s or `TileGrid`'s frame: a region headed like a `GroupedSection`, holding a list. */
export function GridSection({ header, action, className, children, after }: GridSectionProps) {
  const headerId = useId();
  return (
    <section aria-labelledby={headerId}>
      <div className="flex items-end justify-between gap-2 px-4 pb-1.5">
        <h2 id={headerId} className="text-footnote text-secondary-label uppercase">
          {header}
        </h2>
        {action !== undefined && (
          <Link size="small" to={action.to} state={action.state}>
            {action.label}
          </Link>
        )}
      </div>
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
