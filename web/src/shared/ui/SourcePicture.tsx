import { useState, type ReactNode } from 'react';
import { Icon } from './Icon';

/**
 * The sites a Link's source has an icon of its own for; `web` is any other, `phone` none: a video
 * from the phone, saved without an address.
 */
export type LinkSourceKind = 'instagram' | 'youtube' | 'telegram' | 'threads' | 'web' | 'phone';

// Written out whole so Tailwind finds each class.
const BACKGROUNDS: Record<LinkSourceKind, string> = {
  instagram: 'bg-icon-pink',
  youtube: 'bg-icon-red',
  telegram: 'bg-icon-blue',
  threads: 'bg-icon-purple',
  web: 'bg-icon-grey',
  phone: 'bg-icon-indigo',
};

/** Our own simple drawings: lucide has no brand icons. */
const DRAWINGS: Record<Exclude<LinkSourceKind, 'web' | 'phone'>, ReactNode> = {
  instagram: (
    <g fill="none" stroke="currentColor" strokeWidth="2">
      <rect x="3" y="3" width="18" height="18" rx="5" />
      <circle cx="12" cy="12" r="4.25" />
      <circle cx="17" cy="7" r="1.25" fill="currentColor" stroke="none" />
    </g>
  ),
  youtube: (
    <path
      fill="currentColor"
      fillRule="evenodd"
      d="M6 5h12a4 4 0 0 1 4 4v6a4 4 0 0 1-4 4H6a4 4 0 0 1-4-4V9a4 4 0 0 1 4-4Zm4 3.75v6.5L15.5 12Z"
    />
  ),
  telegram: (
    <path
      fill="currentColor"
      d="M21.4 3.7 18.3 19c-.2 1-.9 1.300-1.700.800l-4.700-3.500-2.300 2.200c-.3.3-.5.500-1 .500l.3-4.900 8.900-8c.4-.4-.1-.5-.6-.2L6.200 12.800l-4.700-1.500c-1-.3-1-1 .2-1.500l18.300-7c.900-.3 1.600.2 1.400.900Z"
    />
  ),
  threads: (
    <g fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round">
      <circle cx="12" cy="12" r="3.75" />
      <path d="M15.75 8.25v4.75a2.75 2.75 0 0 0 5.5 0V12a9.25 9.25 0 1 0-3.75 7.4" />
    </g>
  ),
};

interface SourcePictureProps {
  source: LinkSourceKind;
  /** The address of the page's own picture; `null` for none. */
  picture?: string | null;
}

/**
 * The picture of a Link's row (it fills a `RowPicture`): its source's icon, white on the source's
 * colour, a globe for any other site or a camera for a video from the phone. The page's own `picture` covers it once it is loaded: until
 * then, and when it can't be, the icon shows, in the same room. Decorative: the row names the source.
 */
export function SourcePicture({ source, picture = null }: SourcePictureProps) {
  const [loaded, setLoaded] = useState<string>();
  return (
    <span
      aria-hidden="true"
      data-source={source}
      className={`relative flex size-full items-center justify-center text-on-icon ${BACKGROUNDS[source]}`}
    >
      {source === 'web' || source === 'phone' ? (
        <Icon name={source === 'web' ? 'web' : 'video'} size={22} />
      ) : (
        <svg viewBox="0 0 24 24" width={22} height={22} focusable="false">
          {DRAWINGS[source]}
        </svg>
      )}
      {picture !== null && (
        <img
          src={picture}
          alt=""
          draggable={false}
          loading="lazy"
          className="absolute inset-0 size-full object-cover"
          // Not `hidden`: a lazy picture without a box is never loaded.
          style={{ visibility: loaded === picture ? 'visible' : 'hidden' }}
          onLoad={() => {
            setLoaded(picture);
          }}
          onError={() => {
            setLoaded(undefined);
          }}
        />
      )}
    </span>
  );
}
