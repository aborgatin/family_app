import { createContext, useContext, useId, useState, type ReactNode } from 'react';
import { useTranslation } from 'react-i18next';
import { Link as RouterLink } from 'react-router';
import { CountBadge } from './CountBadge';
import { CONTROL_FOCUS } from './fieldFocus';
import type { IconName } from './Icon';
import { IconSquare, type IconColor } from './IconSquare';
import { Toast } from './Toast';

/** Shows a message in the grid's `Toast`: what an upcoming Tile will be. */
const ShowToast = createContext<(message: string) => void>(() => undefined);

interface TileGridProps {
  /** Already translated; shown in small capitals above the cell, and names it (a region). */
  header: string;
  /** The `Tile`s, in order. */
  children: ReactNode;
}

/**
 * A grouped cell of `Tile`s, four to a row on every width (Home «Разделы»), headed like a
 * `GroupedSection`. It holds the `Toast` an upcoming Tile shows: one at a time, the latest tap's.
 */
export function TileGrid({ header, children }: TileGridProps) {
  const headerId = useId();
  const [toast, setToast] = useState<string>();
  return (
    <section aria-labelledby={headerId}>
      <h2 id={headerId} className="px-4 pb-1.5 text-footnote text-secondary-label uppercase">
        {header}
      </h2>
      <ul
        // Safari drops the list role of a list without markers.
        role="list"
        aria-labelledby={headerId}
        className="grid grid-cols-4 gap-y-4 rounded-xl bg-cell px-2 py-4"
      >
        <ShowToast value={setToast}>{children}</ShowToast>
      </ul>
      <Toast
        message={toast}
        tone="info"
        onClose={() => {
          setToast(undefined);
        }}
      />
    </section>
  );
}

interface TileBase {
  /** Already translated short name under the square («Медкарта»). */
  label: string;
  /** The white picture on the square. */
  icon: IconName;
  /** The square's colour. */
  color: IconColor;
}

type TileProps = TileBase &
  (
    | {
        /** An in-app path: the tile is a link. */
        to: string;
        /** A count in the corner (`CountBadge`), hidden at 0. */
        badge?: { count: number; label: string };
      }
    | {
        /** Already translated: an upcoming module's toast, shown on tap; the tile is greyed. */
        soon: string;
      }
  );

const TARGET =
  'relative flex w-full flex-col items-center gap-1.5 rounded-xl py-1 text-label no-underline ' +
  `select-none transition-opacity duration-150 ${CONTROL_FOCUS}`;

/**
 * One tile of a `TileGrid`: a 52px `IconSquare` with its label under it, a link to the module's
 * screen; or, for an upcoming module (`soon`), a button at reduced opacity captioned «скоро» that
 * shows what it will be in a `Toast`.
 */
export function Tile(props: TileProps) {
  const { t } = useTranslation();
  const showToast = useContext(ShowToast);
  const { label, icon, color } = props;
  const square = <IconSquare icon={icon} color={color} large />;
  const name = <span className="max-w-full truncate px-0.5 text-caption">{label}</span>;
  if ('soon' in props) {
    const soon = t('ui.soon');
    return (
      <li className="min-w-0">
        <button
          type="button"
          aria-label={`${label}, ${soon}`}
          onClick={() => {
            showToast(props.soon);
          }}
          className={`${TARGET} cursor-pointer opacity-45 hover:opacity-35 active:opacity-30`}
        >
          {square}
          {name}
          <span className="-mt-1.5 text-caption text-secondary-label">{soon}</span>
        </button>
      </li>
    );
  }
  const badge = props.badge !== undefined && props.badge.count > 0 ? props.badge : undefined;
  return (
    <li className="min-w-0">
      <RouterLink
        to={props.to}
        // Inline text joins without a space: the count's words are named after a comma.
        {...(badge !== undefined && { 'aria-label': `${label}, ${badge.label}` })}
        className={`${TARGET} hover:opacity-85 active:opacity-70`}
      >
        {square}
        {name}
        {badge !== undefined && (
          <span className="absolute top-0 left-1/2 ml-4 -translate-y-1/3">
            <CountBadge count={badge.count} label={badge.label} />
          </span>
        )}
      </RouterLink>
    </li>
  );
}
