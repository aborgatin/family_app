import { useState, type ReactNode } from 'react';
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
        <PictureFrame shape="w-full rounded-2xl aspect-square">{picture}</PictureFrame>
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
  return (
    <PictureFrame shape="w-full rounded-2xl aspect-16/10 sm:aspect-2/1">{picture}</PictureFrame>
  );
}

/** The small square picture of a `ListRow` (`leading`); hairlines start at the text beside it. */
export function RowPicture({ picture }: { picture: ReactNode }) {
  return (
    <span data-row-picture className="my-1.5 block">
      <PictureFrame shape="size-10 rounded-lg">{picture}</PictureFrame>
    </span>
  );
}

interface CoverPictureProps {
  /** The photo's address; `null` when there is none, `undefined` while that isn't known yet. */
  src: string | null | undefined;
  /** Shown without a photo, or when the browser can't draw it (a `DefaultCover`). */
  fallback: ReactNode;
}

/**
 * A photo filling its frame (`PictureCard`, `CoverHeader`, `RowPicture`), cut to its shape. While
 * `src` isn't known the frame stays empty, so the fallback doesn't flash before the photo.
 * Decoration, as the `DefaultCover`: whoever shows it names what it is of.
 */
export function CoverPicture({ src, fallback }: CoverPictureProps) {
  const [broken, setBroken] = useState<string>();
  if (src === undefined) return null;
  if (src === null || src === broken) return fallback;
  return (
    <img
      src={src}
      alt=""
      draggable={false}
      className="size-full object-cover"
      onError={() => {
        setBroken(src);
      }}
    />
  );
}

/** A rounded frame its picture fills, with a hairline that keeps a pale one off the page. */
function PictureFrame({ shape, children }: { shape: string; children: ReactNode }) {
  return (
    <span
      className={
        `relative block overflow-hidden ${shape} after:pointer-events-none ` +
        'after:absolute after:inset-0 after:rounded-[inherit] after:inset-ring after:inset-ring-swatch-edge'
      }
    >
      {children}
    </span>
  );
}
