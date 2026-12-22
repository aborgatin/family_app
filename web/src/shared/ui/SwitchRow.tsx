import { useId, type ReactNode } from 'react';
import { Badge } from './Badge';
import { ROW_FRAME, useSectionRow } from './GroupedSection';
import { LEADING_INSET } from './ListRow';
import type { SortableRow } from './SortableList';
import { Spinner } from './Spinner';

interface SwitchRowProps {
  /** Already translated; names the switch, shown at the left of the row. */
  label: string;
  /** Names the row for the group footer's messages (`SectionMessage.row`). */
  name: string;
  value: boolean;
  onChange: (value: boolean) => void;
  /** Shows the spinner before the switch while the change saves (`useAutoSaveChoice()`). */
  busy?: boolean;
  /** The switch can't be flipped now (it depends on another one): dimmed, skipped by Tab. */
  disabled?: boolean;
  /** Before the label: an `IconSquare`, in the slot a `ListRow`'s `leading` has. */
  leading?: ReactNode;
  /** Already translated, a word or two (a `Badge` after the label); describes the switch. */
  badge?: string;
  /**
   * From a `SortableList` around the rows (in a `GroupedSection` with `edit`): makes the row an
   * item of its list, with the drag handle after the switch.
   */
  sortable?: SortableRow;
}

/**
 * An on/off setting as a row of a GroupedSection, as an iOS switch: the label at the left, the
 * switch at the right. A checkbox with `role="switch"`: Tab reaches it, Space flips it; a tap
 * anywhere on the row flips it too, except on the drag handle of a `sortable` one. A disabled one is dimmed and flips on nothing.
 */
export function SwitchRow({
  label,
  name,
  value,
  onChange,
  busy = false,
  disabled = false,
  leading,
  badge,
  sortable,
}: SwitchRowProps) {
  const id = useId();
  const labelId = `${id}-label`;
  const badgeId = `${id}-badge`;
  const { describedBy, invalid } = useSectionRow(name);
  const descriptions = [badge !== undefined && badgeId, describedBy].filter(Boolean).join(' ');
  const inset = leading === undefined ? '' : LEADING_INSET;
  const layout =
    `flex items-center gap-3 select-none ` +
    (disabled ? 'cursor-default opacity-40' : 'cursor-pointer');
  const row = (
    <label
      htmlFor={id}
      className={
        sortable === undefined
          ? `${ROW_FRAME} ${inset} ${layout}`
          : `min-w-0 flex-1 self-stretch ${layout}`
      }
    >
      {leading !== undefined && (
        <span className="flex min-w-8 shrink-0 justify-center pointer-fine:min-w-7">{leading}</span>
      )}
      <span className="flex min-w-0 flex-1 items-center gap-2 py-2.5">
        <span id={labelId} className={`min-w-0 ${invalid ? 'text-destructive' : ''}`}>
          {label}
        </span>
        {badge !== undefined && (
          <span id={badgeId} className="flex shrink-0">
            <Badge>{badge}</Badge>
          </span>
        )}
      </span>
      {busy && <Spinner />}
      <input
        id={id}
        name={name}
        type="checkbox"
        role="switch"
        checked={value}
        disabled={disabled}
        onChange={(event) => {
          onChange(event.target.checked);
        }}
        aria-labelledby={labelId}
        aria-invalid={invalid}
        aria-describedby={descriptions === '' ? undefined : descriptions}
        className="peer sr-only"
      />
      <span aria-hidden="true" className={TRACK}>
        <span className={THUMB} />
      </span>
    </label>
  );
  if (sortable === undefined) return row;
  return (
    <div
      role="listitem"
      ref={(element) => {
        sortable.ref(element);
      }}
      style={sortable.style}
      className={
        `${ROW_FRAME} ${inset} flex items-center gap-3 bg-cell` +
        (sortable.dragging ? ' z-20 shadow-lg before:hidden' : '')
      }
    >
      {row}
      {sortable.handle}
    </div>
  );
}

// iOS: a 51×31 track with a 27px thumb; with a fine pointer (macOS) a smaller 38×22. The thumb
// moves by the track's inner width less its own: 20px, 16px.
const TRACK =
  'flex shrink-0 items-center rounded-full bg-fill p-0.5 transition-colors duration-150 ' +
  'pointer-coarse:h-7.75 pointer-coarse:w-12.75 pointer-fine:h-5.5 pointer-fine:w-9.5 ' +
  'peer-checked:bg-accent peer-focus-visible:outline-2 peer-focus-visible:outline-offset-2 ' +
  'peer-focus-visible:outline-accent';
const THUMB =
  'aspect-square h-full rounded-full bg-on-accent shadow-sm transition-transform duration-150 ' +
  'pointer-coarse:[.peer:checked~*_&]:translate-x-5 pointer-fine:[.peer:checked~*_&]:translate-x-4';
