import { Icon, type IconName } from './Icon';

/** The colours of an icon square, each a token pair with the white picture (`on-icon`). */
export const ICON_COLORS = [
  'red',
  'orange',
  'green',
  'teal',
  'blue',
  'indigo',
  'purple',
  'pink',
  'grey',
] as const;

export type IconColor = (typeof ICON_COLORS)[number];

// Written out whole so Tailwind finds each class.
const BACKGROUNDS: Record<IconColor, string> = {
  red: 'bg-icon-red',
  orange: 'bg-icon-orange',
  green: 'bg-icon-green',
  teal: 'bg-icon-teal',
  blue: 'bg-icon-blue',
  indigo: 'bg-icon-indigo',
  purple: 'bg-icon-purple',
  pink: 'bg-icon-pink',
  grey: 'bg-icon-grey',
};

/** An icon square's picture and colour: a List icon, IconChoice's value. */
export interface IconValue<T extends IconName = IconName> {
  /** The picture, white. */
  icon: T;
  /** The square's colour. */
  color: IconColor;
}

/** A List's Visibility as a badge on its icon: a lock (Private) or two people (Shared). */
export type IconBadge = 'private' | 'shared';

// Private stands out; Shared, the usual case, is quieter.
const BADGE_COLORS: Record<IconBadge, string> = {
  private: 'bg-label text-cell',
  shared: 'bg-tertiary-label text-label',
};

interface IconSquareProps extends IconValue {
  /** The 52px square of a `Tile` instead of a row's. */
  large?: boolean;
  /** A small circle at the bottom-right corner with the List's Visibility (decorative too). */
  badge?: IconBadge;
}

/**
 * A white picture on a coloured rounded square, iOS Settings style: a List's icon as a `ListRow`
 * `leading` (32px, 28px with a fine pointer), or with `large` a `Tile`'s 52px square. Decorative:
 * the row's title or the tile's label names what it stands for. With `badge`, a 19px circle with a
 * 13px picture and a 2px `cell` ring at the bottom-right corner; the row names the Visibility.
 */
export function IconSquare({ icon, color, large = false, badge }: IconSquareProps) {
  const size = large
    ? 'size-13 rounded-xl'
    : 'size-8 rounded-lg pointer-fine:size-7 pointer-fine:rounded-md';
  return (
    <span
      aria-hidden="true"
      data-icon={icon}
      data-color={color}
      data-badge={badge}
      className={`relative flex shrink-0 items-center justify-center text-on-icon ${size} ${BACKGROUNDS[color]}`}
    >
      <Icon name={icon} size={large ? 28 : 18} />
      {badge !== undefined && (
        <span
          className={`absolute -right-1.5 -bottom-1.5 flex size-[19px] items-center justify-center rounded-full ring-2 ring-cell ${BADGE_COLORS[badge]}`}
        >
          <Icon name={badge} size={13} />
        </span>
      )}
    </span>
  );
}

interface IconSquareButtonProps extends IconValue {
  /** Already translated; names the button («Иконка»). */
  label: string;
  onClick: () => void;
}

/**
 * An IconSquare as a button that opens its choice (IconChoice): the new List sheet's «Иконка» next
 * to «Название». 44px target on touch; the accent ring on keyboard focus.
 */
export function IconSquareButton({ label, onClick, ...square }: IconSquareButtonProps) {
  return (
    <button
      type="button"
      aria-label={label}
      onClick={onClick}
      className="flex shrink-0 cursor-pointer items-center justify-center rounded-lg outline-none focus-visible:ring-2 focus-visible:ring-accent focus-visible:ring-offset-2 focus-visible:ring-offset-cell pointer-coarse:min-h-11 pointer-coarse:min-w-11 pointer-fine:rounded-md"
    >
      <IconSquare {...square} />
    </button>
  );
}
