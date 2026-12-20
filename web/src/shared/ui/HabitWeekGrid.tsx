import { ROW_FRAME } from './GroupedSection';

/** One day of a `HabitWeekGrid`. */
export interface HabitWeekDay {
  /** The day, as the grid hands it back to `onChange` (`YYYY-MM-DD`). */
  day: string;
  /** Already translated; shown above the circle («пн»). */
  weekday: string;
  /** Shown in the circle: the day of the month. */
  date: string;
  /** Already translated; the checkbox's accessible name («понедельник, 7 декабря»). */
  name: string;
  checked: boolean;
  /** A day to come: shown, but it can't be checked in. */
  disabled: boolean;
}

interface HabitWeekGridProps {
  /** Already translated; names the group of days («Неделя «Бег»»). */
  label: string;
  /** Monday to Sunday. */
  days: readonly HabitWeekDay[];
  /** Called with the day and its new state when the Member taps, clicks or presses Space. */
  onChange: (day: string, checked: boolean) => void;
}

/**
 * A Habit's week (spec #151): Monday to Sunday, each day a circle with its date under its
 * weekday, filled in the accent colour when checked in, an empty ring when not, dimmed and not
 * tappable for the days to come. A row of its own in a `GroupedSection`; a group of checkboxes for
 * assistive technology.
 */
export function HabitWeekGrid({ label, days, onChange }: HabitWeekGridProps) {
  return (
    <div className={`${ROW_FRAME} py-2`}>
      <div role="group" aria-label={label} className="grid grid-cols-7">
        {days.map(({ day, weekday, date, name, checked, disabled }) => (
          <div key={day} className="flex flex-col items-center gap-0.5">
            <span aria-hidden="true" className="text-caption text-secondary-label">
              {weekday}
            </span>
            <button
              type="button"
              role="checkbox"
              aria-checked={checked}
              aria-label={name}
              disabled={disabled}
              onClick={() => {
                onChange(day, !checked);
              }}
              className={
                'flex shrink-0 items-center justify-center rounded-full enabled:cursor-pointer ' +
                'pointer-coarse:size-11 pointer-fine:size-8 focus-visible:outline-2 ' +
                'focus-visible:outline-offset-[-2px] focus-visible:outline-accent'
              }
            >
              <span
                aria-hidden="true"
                className={
                  'flex size-8 items-center justify-center rounded-full text-footnote ' +
                  'tabular-nums transition-colors duration-100 pointer-fine:size-7 ' +
                  (checked
                    ? 'bg-accent-fill font-semibold text-on-accent'
                    : disabled
                      ? 'text-tertiary-label'
                      : 'border-[1.5px] border-secondary-label text-label')
                }
              >
                {date}
              </span>
            </button>
          </div>
        ))}
      </div>
    </div>
  );
}
