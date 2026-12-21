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

interface IconSquareProps {
  /** The picture, white. */
  icon: IconName;
  /** The square's colour. */
  color: IconColor;
}

/**
 * A white picture on a coloured rounded square, iOS Settings style: a List's icon as a `ListRow`
 * `leading` (32px, 28px with a fine pointer). Decorative: the row's title names what it stands for.
 */
export function IconSquare({ icon, color }: IconSquareProps) {
  return (
    <span
      aria-hidden="true"
      data-icon={icon}
      data-color={color}
      className={`flex size-8 shrink-0 items-center justify-center rounded-lg text-on-icon pointer-fine:size-7 pointer-fine:rounded-md ${BACKGROUNDS[color]}`}
    >
      <Icon name={icon} size={18} />
    </span>
  );
}
