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

/**
 * A white picture on a coloured rounded square, iOS Settings style: a List's icon as a `ListRow`
 * `leading` (32px, 28px with a fine pointer). Decorative: the row's title names what it stands for.
 */
export function IconSquare({ icon, color }: IconValue) {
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
