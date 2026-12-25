import { useId } from 'react';
import { ROW_CLASSES, useSectionRow } from './GroupedSection';
import type { Direction } from './sidewaysSwipe';
import { Spinner } from './Spinner';

interface SegmentedControlProps<T extends string> {
  /** Already translated; names the choice, shown inline at the left of the row. */
  label: string;
  /**
   * Keeps the label for screen readers only and gives the segments the whole row, for a choice
   * whose options say it all (Visibility «Личный» / «Общий»). Not for auto-saved rows yet: the
   * `busy` spinner sits next to the label.
   */
  labelHidden?: boolean;
  /** Names the row for the group footer's messages (`SectionMessage.row`). */
  name: string;
  /** Two or three choices; labels already translated. */
  options: readonly { value: T; label: string }[];
  /** `undefined` while nothing is chosen: no segment is selected. */
  value: T | undefined;
  onChange: (value: T) => void;
  /** Shows the spinner left of the segments while the choice saves (`useAutoSaveChoice()`). */
  busy?: boolean;
  /**
   * The segments are the tabs of the screen, not a choice: on touch a swipe to the left or right
   * anywhere on the screen, which needs a back button, moves between them (`SwipeBack`). One per
   * screen.
   */
  tabs?: boolean;
}

const TABS_MARK = 'data-tabs';
const TURNING_TO_MARK = 'data-turning-to';

/**
 * A row of a GroupedSection that picks one of a few choices, as an iOS segmented control. The
 * segments are radios: Tab reaches the group, arrow keys move the choice, Space picks one.
 */
export function SegmentedControl<T extends string>({
  label,
  labelHidden = false,
  name,
  options,
  value,
  onChange,
  busy = false,
  tabs = false,
}: SegmentedControlProps<T>) {
  const id = useId();
  const labelId = `${id}-label`;
  const { describedBy, invalid } = useSectionRow(name);
  return (
    <div
      role="radiogroup"
      aria-labelledby={labelId}
      aria-describedby={describedBy}
      aria-invalid={invalid}
      className={`${ROW_CLASSES} py-1.5`}
      {...(tabs && { [TABS_MARK]: '' })}
    >
      <span className={labelHidden ? 'sr-only' : 'flex items-center gap-2'}>
        <span id={labelId} className={invalid ? 'text-destructive' : undefined}>
          {label}
        </span>
        {busy && <Spinner />}
      </span>
      <div
        className={`group/segments grid auto-cols-fr grid-flow-col gap-0.5 rounded-lg bg-fill p-0.5 ${labelHidden ? 'col-span-full' : ''}`}
      >
        {options.map((option) => (
          <label
            key={option.value}
            className="flex min-w-0 cursor-pointer pointer-coarse:-my-2 pointer-coarse:py-2"
          >
            <input
              type="radio"
              name={id}
              value={option.value}
              checked={value === option.value}
              onChange={() => {
                onChange(option.value);
              }}
              className="peer sr-only"
            />
            <span className={SEGMENT}>{option.label}</span>
          </label>
        ))}
      </div>
    </div>
  );
}

/** Whether the screen on show has tabs. */
export function hasTabs(): boolean {
  return document.querySelector(`[${TABS_MARK}]`) !== null;
}

/** The tab next to the chosen one on the screen on show, if there is one: pressing it chooses it. */
export function tabBeside(side: Direction): HTMLElement | undefined {
  const tabs = [...document.querySelectorAll<HTMLInputElement>(`[${TABS_MARK}] input`)];
  return tabs[tabs.findIndex((tab) => tab.checked) + (side === 'left' ? -1 : 1)];
}

/** Lights the tab that letting go of a swipe turns to, as if it were chosen; `undefined`: none. */
export function lightTab(tab: HTMLElement | undefined) {
  for (const lit of document.querySelectorAll(`[${TURNING_TO_MARK}]`)) {
    if (lit !== tab) lit.removeAttribute(TURNING_TO_MARK);
  }
  tab?.setAttribute(TURNING_TO_MARK, '');
}

const SEGMENT =
  'flex min-w-0 flex-1 items-center justify-center truncate rounded-md px-1 text-footnote ' +
  'font-semibold ' +
  'select-none pointer-coarse:min-h-8 pointer-fine:min-h-6 ' +
  'peer-checked:bg-segment peer-checked:shadow-sm ' +
  // The tab a swipe would turn to is lit instead of the chosen one (`lightTab`).
  'group-has-data-turning-to/segments:peer-checked:bg-transparent ' +
  'group-has-data-turning-to/segments:peer-checked:shadow-none ' +
  'peer-data-turning-to:bg-segment peer-data-turning-to:shadow-sm ' +
  'peer-focus-visible:outline-2 peer-focus-visible:outline-offset-1 ' +
  'peer-focus-visible:outline-accent';
