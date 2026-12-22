import { CONTROL_FOCUS } from './fieldFocus';

/** One filter of a `FilterChips` row. */
export interface FilterChip {
  /** Already translated («До 30 мин»). */
  label: string;
  /** Whether the list is narrowed by it now. */
  on: boolean;
  onChange: (on: boolean) => void;
}

interface FilterChipsProps {
  /** Already translated; names the group for assistive technology («Фильтры»). */
  label: string;
  filters: readonly FilterChip[];
}

/**
 * A row of filters over a list, each a pill that narrows it on its own, any number at once: grey
 * while off, filled with the accent while on. Toggle buttons (`aria-pressed`): Tab reaches each,
 * Space or Enter flips it. Wraps when they don't fit.
 */
export function FilterChips({ label, filters }: FilterChipsProps) {
  return (
    <div role="group" aria-label={label} className="flex flex-wrap gap-2">
      {filters.map((filter) => (
        <button
          key={filter.label}
          type="button"
          aria-pressed={filter.on}
          onClick={() => {
            filter.onChange(!filter.on);
          }}
          className={
            // On touch the target reaches 6px past the 32px pill, above and below.
            'relative inline-flex cursor-pointer items-center rounded-full px-3.5 text-subhead ' +
            'select-none transition-colors duration-150 active:opacity-70 pointer-coarse:h-8 ' +
            'pointer-fine:h-7 pointer-coarse:after:absolute pointer-coarse:after:inset-x-0 ' +
            `pointer-coarse:after:-inset-y-1.5 ${CONTROL_FOCUS} ` +
            (filter.on ? 'bg-accent-fill text-on-accent' : 'bg-fill text-label')
          }
        >
          {filter.label}
        </button>
      ))}
    </div>
  );
}
