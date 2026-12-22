import type { ReactNode } from 'react';
import { CONTROL_FOCUS } from './fieldFocus';
import { RouterLink } from './linkState';

interface PictureGridProps {
  /** Already translated; names the list. */
  label: string;
  /** The `PictureCard`s, in order. */
  children: ReactNode;
}

/** `PictureCard`s two to a row, on narrow and wide windows alike: the pictures do the work. */
export function PictureGrid({ label, children }: PictureGridProps) {
  return (
    // Safari drops the list role of a list without markers.
    <ul role="list" aria-label={label} className="grid grid-cols-2 gap-x-3 gap-y-5">
      {children}
    </ul>
  );
}

interface PictureCardProps {
  /** An in-app path: the card is a link. */
  to: string;
  /** Already translated; up to two lines under the picture. */
  title: string;
  /** Already translated; one smaller line under the title («60 мин»). */
  subtitle?: string;
  /** Fills the square: a picture, or a `DefaultCover`. */
  picture: ReactNode;
}

/** A card of a `PictureGrid`: a large square picture with the title and a subtitle under it. */
export function PictureCard({ to, title, subtitle, picture }: PictureCardProps) {
  return (
    <li className="min-w-0">
      <RouterLink
        to={to}
        className={
          'block rounded-2xl text-label no-underline select-none transition-opacity duration-150 ' +
          `hover:opacity-85 active:opacity-70 ${CONTROL_FOCUS}`
        }
      >
        <PictureFrame shape="aspect-square">{picture}</PictureFrame>
        <span className="mt-2 line-clamp-2 px-1 text-body font-semibold wrap-break-word">
          {title}
        </span>
        {subtitle !== undefined && (
          <>
            {' '}
            <span className="block truncate px-1 text-subhead text-secondary-label">
              {subtitle}
            </span>
          </>
        )}
      </RouterLink>
    </li>
  );
}

/** The picture a screen is about, across the whole column at the top of a `Page`. */
export function CoverHeader({ picture }: { picture: ReactNode }) {
  return <PictureFrame shape="aspect-16/10 sm:aspect-2/1">{picture}</PictureFrame>;
}

/** A rounded frame its picture fills, with a hairline that keeps a pale one off the page. */
function PictureFrame({ shape, children }: { shape: string; children: ReactNode }) {
  return (
    <span
      className={
        `relative block w-full overflow-hidden rounded-2xl ${shape} after:pointer-events-none ` +
        'after:absolute after:inset-0 after:rounded-2xl after:inset-ring after:inset-ring-swatch-edge'
      }
    >
      {children}
    </span>
  );
}
