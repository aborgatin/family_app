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
 * A grouped cell of `Tile`s, four to a row on every width (Home «Разделы»), headed like a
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
 * One value spaces the squares both ways: `--tile-gap`, the space between two neighbouring squares
 * on a row, a quarter of the list (`25cqw`, the list being its own container) less the 52px square:
 * 33.5px at a 390px phone. Each tile pads itself by half of it above and below, so the rows sit
 * `--tile-gap` apart too, from the bottom of one row's «скоро» line to the next row's squares. The
 * list's 8px padding all round then puts the outer squares as far from the cell's edges both ways.
 */
const GRID = '@container grid grid-cols-4 rounded-xl bg-cell p-2 [--tile-gap:calc(25cqw-52px)]';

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
  'relative flex w-full flex-col items-center gap-1.5 rounded-xl py-[calc(var(--tile-gap)/2)] ' +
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
          <span className="absolute top-[calc(var(--tile-gap)/2)] left-1/2 ml-4 -translate-y-1/3">
            <CountBadge count={badge.count} label={badge.label} />
          </span>
        )}
      </RouterLink>
    </li>
  );
}
