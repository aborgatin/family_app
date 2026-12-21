interface InitialsProps {
  /** The person's name; the circle shows its first letter. */
  name: string;
  /** The 56px circle of the profile card at the top of Settings instead of a row's. */
  large?: boolean;
}

/**
 * A grey circle with a name's initial, before a Member's name in a row, or `large` on the profile
 * card of Settings. Decorative. (Not a Child
 * avatar: that is a drawing a Child is shown with, `ChildAvatar`.)
 */
export function Initials({ name, large = false }: InitialsProps) {
  return (
    <span
      aria-hidden="true"
      className={
        'flex shrink-0 items-center justify-center rounded-full bg-secondary-label ' +
        'font-semibold text-cell uppercase ' +
        (large ? 'size-14 text-title3' : 'size-8 text-subhead pointer-fine:size-7')
      }
    >
      {Array.from(name.trim())[0] ?? ''}
    </span>
  );
}
