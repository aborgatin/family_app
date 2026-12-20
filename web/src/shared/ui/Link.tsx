import { Link as RouterLink } from 'react-router';
import { ControlInside, type ControlContent } from './Button';
import { controlClasses, type ControlSize, type ControlVariant } from './controlStyles';

type LinkProps = ControlContent & {
  /** An in-app path. */
  to: string;
  /** Looks like the Button of the same variant; defaults to `plain` (accent text). */
  variant?: ControlVariant;
  /** `small`: footnote-sized, for a section footer. */
  size?: ControlSize;
};

/** Goes to another screen of the app. Use `Button` for anything that does something. */
export function Link({ to, variant = 'plain', size = 'regular', ...content }: LinkProps) {
  return (
    <RouterLink to={to} aria-label={content.label} className={controlClasses(variant, size)}>
      <ControlInside {...content} />
    </RouterLink>
  );
}
