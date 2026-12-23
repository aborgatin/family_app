import { CHIP, CHIP_BUTTON } from './chipStyles';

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
            `${CHIP} ${CHIP_BUTTON} px-3.5 select-none transition-colors duration-150 ` +
            'active:opacity-70 ' +
            (filter.on ? 'bg-accent-fill text-on-accent' : 'bg-fill text-label')
          }
        >
          {filter.label}
        </button>
      ))}
    </div>
  );
}
