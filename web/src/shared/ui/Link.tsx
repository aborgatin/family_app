import { RouterLink } from './linkState';
import { ControlInside, type ControlContent } from './Button';
import { controlClasses, type ControlSize, type ControlVariant } from './controlStyles';

type LinkProps = ControlContent & {
  /** An in-app path. */
  to: string;
  /** Goes into the history entry it opens (where the screen was opened from). */
  state?: unknown;
  /** Looks like the Button of the same variant; defaults to `plain` (accent text). */
  variant?: ControlVariant;
  /** `small`: footnote-sized, for a section footer. */
  size?: ControlSize;
  /** Marks the back button of a nav bar: only `BackLink` sets it. */
  'data-back-link'?: '';
};

/** Goes to another screen of the app. Use `Button` for anything that does something. */
export function Link({
  to,
  state,
  variant = 'plain',
  size = 'regular',
  'data-back-link': backMark,
  ...content
}: LinkProps) {
  return (
    <RouterLink
      to={to}
      state={state}
      aria-label={content.label}
      data-back-link={backMark}
      className={controlClasses(variant, size)}
    >
      <ControlInside {...content} />
    </RouterLink>
  );
}
