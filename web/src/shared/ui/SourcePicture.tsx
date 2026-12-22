import type { ReactNode } from 'react';
import { Icon } from './Icon';

/** The sites a Link's source has an icon of its own for; `web` is any other. */
export type LinkSourceKind = 'instagram' | 'youtube' | 'telegram' | 'web';

// Written out whole so Tailwind finds each class.
const BACKGROUNDS: Record<LinkSourceKind, string> = {
  instagram: 'bg-icon-pink',
  youtube: 'bg-icon-red',
  telegram: 'bg-icon-blue',
  web: 'bg-icon-grey',
};

/** Our own simple drawings: lucide has no brand icons. */
const DRAWINGS: Record<Exclude<LinkSourceKind, 'web'>, ReactNode> = {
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
};

interface SourcePictureProps {
  source: LinkSourceKind;
}

/**
 * The 48px picture of a Link's row (`ListRow`'s `picture`): its source's icon, white on a coloured
 * rounded square, or a globe for any other site. The size is a small picture's, so a page's own
 * picture can take its place without moving the text. Decorative: the row names the source.
 */
export function SourcePicture({ source }: SourcePictureProps) {
  return (
    <span
      aria-hidden="true"
      data-source={source}
      className={`flex size-12 items-center justify-center rounded-lg text-on-icon ${BACKGROUNDS[source]}`}
    >
      {source === 'web' ? (
        <Icon name="web" size={26} />
      ) : (
        <svg viewBox="0 0 24 24" width={26} height={26} focusable="false">
          {DRAWINGS[source]}
        </svg>
      )}
    </span>
  );
}
