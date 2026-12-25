import type { ComponentProps } from 'react';
import { Icon } from './Icon';

interface SelectPillProps<T extends string> extends Pick<
  ComponentProps<'select'>,
  'id' | 'name' | 'disabled' | 'aria-label' | 'aria-invalid' | 'aria-describedby'
> {
  /** The choices, in order; labels already translated (or names). */
  options: readonly { value: T; label: string }[];
  /** The current choice: one of `options`. */
  value: T;
  onChange: (value: T) => void;
}

/**
 * The current choice in a grey pill with ⌄, opening the browser's own menu: the control of a
 * `SelectRow`, and of a `SumRow`'s currency. Only rows of the kit place it.
 */
export function SelectPill<T extends string>({
  options,
  disabled = false,
  onChange,
  ...select
}: SelectPillProps<T>) {
  return (
    <span className="relative flex min-w-0">
      <select
        {...select}
        disabled={disabled}
        onChange={(event) => {
          onChange(event.target.value as T);
        }}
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
