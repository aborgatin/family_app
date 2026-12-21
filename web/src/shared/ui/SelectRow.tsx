import { useId, type ReactNode } from 'react';
import { ROW_CLASSES, useSectionRow } from './GroupedSection';
import { Icon } from './Icon';
import { LEADING_INSET } from './ListRow';
import { Spinner } from './Spinner';

interface SelectRowProps<T extends string> {
  /** Already translated; shown inline at the left of the row. */
  label: string;
  /** Names the row for the group footer's messages (`SectionMessage.row`). */
  name: string;
  /** The choices, in order; labels already translated (or names). */
  options: readonly { value: T; label: string }[];
  /** The current choice: one of `options`. */
  value: T;
  onChange: (value: T) => void;
  /** Shows the spinner while the choice saves (`useAutoSaveChoice()`). */
  busy?: boolean;
  /** Can't be chosen now: dimmed. */
  disabled?: boolean;
  /**
   * A second, smaller line under the label, wrapped in full (a Life area's Anchor). Not part of
   * the select's name.
   */
  subtitle?: string;
  /** A short secondary text right before the pill (an Area rating's «было 7»). */
  hint?: string;
  /** Decorative, before the label, as a `ListRow`'s (Settings «Тема»'s `IconSquare`). */
  leading?: ReactNode;
}

/**
 * One of several choices as a row of a GroupedSection, for more choices than a `SegmentedControl`
 * holds or ones of unknown length (names): the label at the left, the current choice at the right
 * in the browser's own menu (a pop-up menu on the iPhone and the Mac), as an iOS pop-up button.
 */
export function SelectRow<T extends string>({
  label,
  name,
  options,
  value,
  onChange,
  busy = false,
  disabled = false,
  subtitle,
  hint,
  leading,
}: SelectRowProps<T>) {
  const id = useId();
  const { describedBy, invalid } = useSectionRow(name);

  return (
    <div className={`${ROW_CLASSES} ${leading === undefined ? '' : LEADING_INSET}`}>
      <span className={`flex min-w-0 items-center gap-3 py-2.5 ${disabled ? 'opacity-40' : ''}`}>
        {leading !== undefined && (
          <span className="flex min-w-8 shrink-0 justify-center pointer-fine:min-w-7">
            {leading}
          </span>
        )}
        <span className="flex min-w-0 flex-col">
          <label htmlFor={id} className={`wrap-break-word ${invalid ? 'text-destructive' : ''}`}>
            {label}
          </label>
          {subtitle !== undefined && (
            <span className="text-subhead wrap-break-word text-secondary-label">{subtitle}</span>
          )}
        </span>
      </span>
      <span className="flex min-w-0 items-center justify-end gap-2">
        {busy && <Spinner />}
        {hint !== undefined && (
          <span className="text-subhead whitespace-nowrap text-secondary-label">{hint}</span>
        )}
        <span className="relative flex min-w-0">
          <select
            id={id}
            name={name}
            disabled={disabled}
            value={value}
            onChange={(event) => {
              onChange(event.target.value as T);
            }}
            aria-invalid={invalid}
            aria-describedby={describedBy}
            className={FIELD}
          >
            {options.map((option) => (
              <option key={option.value} value={option.value}>
                {option.label}
              </option>
            ))}
          </select>
          <span className={`${MARK} ${disabled ? 'opacity-40' : ''}`}>
            <Icon name="expand" size={14} />
          </span>
        </span>
      </span>
    </div>
  );
}

/**
 * The choice in a grey pill, right-aligned like a `DateRow`'s value, without the browser's own
 * arrow: the ⌄ mark is drawn over the pill's right end.
 */
const FIELD =
  'my-1.5 min-w-0 max-w-full cursor-pointer appearance-none truncate rounded-md bg-fill py-1 ' +
  'pr-6 pl-2 text-body text-label pointer-fine:my-1 pointer-fine:py-0.5 ' +
  'disabled:cursor-default disabled:opacity-40 ' +
  'outline-none focus-visible:outline-2 focus-visible:outline-solid focus-visible:outline-accent';

const MARK =
  'pointer-events-none absolute inset-y-0 right-1.5 flex items-center text-secondary-label';
