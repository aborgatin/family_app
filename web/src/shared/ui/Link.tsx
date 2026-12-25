import { RouterLink } from './linkState';
import { ControlInside, type ControlContent } from './Button';
import { controlClasses, type ControlSize, type ControlVariant } from './controlStyles';

/** Marks the back button of a nav bar in the page. */
export const BACK_LINK_MARK = 'data-back-link';

type LinkProps = ControlContent & {
  /** An in-app path. */
  to: string;
  /** Goes into the history entry it opens (where the screen was opened from). */
  state?: unknown;
  /** Looks like the Button of the same variant; defaults to `plain` (accent text). */
  variant?: ControlVariant;
  /** `small`: footnote-sized, for a section footer. */
  size?: ControlSize;
  /** The back button of a nav bar: only `BackLink` sets it. */
  isBack?: boolean;
};

/** Goes to another screen of the app. Use `Button` for anything that does something. */
export function Link({
  to,
  state,
  variant = 'plain',
  size = 'regular',
  isBack = false,
  ...content
}: LinkProps) {
  return (
    <RouterLink
      to={to}
      state={state}
      aria-label={content.label}
      {...(isBack && { [BACK_LINK_MARK]: '' })}
      className={controlClasses(variant, size)}
    >
      <ControlInside {...content} />
    </RouterLink>
  );
}
