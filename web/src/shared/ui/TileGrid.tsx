import { createContext, useContext, useState, type ReactNode } from 'react';
import { useTranslation } from 'react-i18next';
import { CountBadge } from './CountBadge';
import { CONTROL_FOCUS } from './fieldFocus';
import { GridSection } from './GridSection';
import type { IconName } from './Icon';
import { IconSquare, type IconColor } from './IconSquare';
import { RouterLink } from './linkState';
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
 * A grouped cell of `Tile`s, as many to a row as fit (Home «Разделы»), headed like a
 * `GroupedSection`. It holds the `Toast` an upcoming Tile shows: one at a time, the latest tap's.
 */
export function TileGrid({ header, children }: TileGridProps) {
  const [toast, setToast] = useState<string>();
  return (
    <GridSection
      header={header}
      className={GRID}
      after={
        <Toast
          message={toast}
          tone="info"
          onClose={() => {
            setToast(undefined);
          }}
        />
      }
    >
      <ShowToast value={setToast}>{children}</ShowToast>
    </GridSection>
  );
}

/**
 * Fixed 76px columns (the 52px square and a one-line «Медкарта» under it), as many to a row as fit,
 * from the left, 12px apart both ways: four to a row at a 390px phone, all six on a desktop.
 */
const GRID = 'grid grid-cols-[repeat(auto-fill,76px)] gap-3 rounded-xl bg-cell p-2';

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
        /** A count in the corner (`CountBadge`), above 0: leave it out at 0. */
        badge?: { count: number; label: string };
      }
    | {
        /** Already translated: an upcoming module's toast, shown on tap; the tile is greyed. */
        soon: string;
      }
  );

const TARGET =
  'relative flex w-full flex-col items-center gap-1.5 rounded-xl ' +
  'text-label no-underline ' +
  `select-none transition-opacity duration-150 ${CONTROL_FOCUS}`;

/** The «скоро» line under the label: every tile keeps it, empty on a live one, so rows are even. */
const CAPTION_LINE = '-mt-1.5 min-h-lh text-caption';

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
          <span className={`${CAPTION_LINE} text-secondary-label`}>{soon}</span>
        </button>
      </li>
    );
  }
  const { badge } = props;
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
        <span aria-hidden="true" className={CAPTION_LINE} />
        {badge !== undefined && (
          <span className="absolute top-0 left-1/2 ml-4 -translate-y-1/3">
            <CountBadge count={badge.count} label={badge.label} />
          </span>
        )}
      </RouterLink>
    </li>
  );
}
