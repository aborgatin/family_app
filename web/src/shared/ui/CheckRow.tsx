import { useId } from 'react';
import { ROW_FRAME } from './GroupedSection';
import { LEADING_INSET } from './ListRow';
import { TickCircle } from './TickCircle';

interface CheckRowProps {
  /** Already translated, or a name; wraps in full and names the checkbox. */
  label: string;
  checked: boolean;
  onChange: (checked: boolean) => void;
}

/**
 * One of several things to pick, as a row of a GroupedSection: the circle of a `DoneToggle` at the
 * left, the label beside it. A checkbox: Tab reaches it, Space ticks it; a tap anywhere on the row
 * does too. For ticking something off a list use `DoneToggle`, for a setting `SwitchRow`.
 */
export function CheckRow({ label, checked, onChange }: CheckRowProps) {
  const id = useId();
  return (
    <label
      htmlFor={id}
      className={
        `${ROW_FRAME} ${LEADING_INSET} flex cursor-pointer items-center gap-3 text-body select-none ` +
        'transition-colors duration-100 hover:bg-cell-pressed/50 active:bg-cell-pressed'
      }
    >
      <input
        id={id}
        type="checkbox"
        checked={checked}
        onChange={(event) => {
          onChange(event.target.checked);
        }}
        className="peer sr-only"
      />
      <span
        aria-hidden="true"
        className={
          'flex min-w-8 shrink-0 justify-center rounded-lg pointer-fine:min-w-7 ' +
          'peer-focus-visible:outline-2 peer-focus-visible:outline-offset-2 ' +
          'peer-focus-visible:outline-accent'
        }
      >
        <TickCircle checked={checked} />
      </span>
      <span className="min-w-0 flex-1 py-2.5 wrap-break-word pointer-fine:py-1.5">{label}</span>
    </label>
  );
}
