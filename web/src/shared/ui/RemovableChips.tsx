import { useId } from 'react';
import { CONTROL_FOCUS } from './fieldFocus';
import { Icon } from './Icon';
import { SectionHeading } from './SectionHeading';

/** One chip of a `RemovableChips` row. */
export interface RemovableChip {
  id: string;
  /** Already translated, or the thing's own name («Борщ»); cut short when it is too long. */
  label: string;
  /** Already translated; what its × does, for assistive technology. */
  removeLabel: string;
  onRemove: () => void;
}

interface RemovableChipsProps {
  /** Already translated; the header above the chips, which names them («Из рецептов»). */
  header: string;
  chips: readonly RemovableChip[];
}

/**
 * What a list below holds the things of, each a grey pill with its name and an ×. Only the × is a
 * button: on touch it is 44px, wider than its picture. The pills wrap; one never gets wider than
 * the row, and a long name is cut with «…».
 */
export function RemovableChips({ header, chips }: RemovableChipsProps) {
  const headerId = useId();
  return (
    <section aria-labelledby={headerId}>
      <div className="px-4 pb-1.5">
        <SectionHeading id={headerId}>{header}</SectionHeading>
      </div>
      <ul className="flex flex-wrap gap-2 pointer-coarse:gap-y-3">
        {chips.map((chip) => (
          <li
            key={chip.id}
            className={
              'inline-flex max-w-full items-center rounded-full bg-fill pl-3.5 text-subhead ' +
              'text-label pointer-coarse:h-8 pointer-fine:h-7'
            }
          >
            <span className="min-w-0 truncate">{chip.label}</span>
            <button
              type="button"
              aria-label={chip.removeLabel}
              onClick={chip.onRemove}
              className={
                'relative inline-flex h-full shrink-0 cursor-pointer items-center justify-center ' +
                'rounded-full text-secondary-label hover:opacity-70 active:opacity-50 ' +
                'pointer-coarse:w-11 pointer-fine:w-8 pointer-coarse:after:absolute ' +
                `pointer-coarse:after:inset-x-0 pointer-coarse:after:-inset-y-1.5 ${CONTROL_FOCUS}`
              }
            >
              <Icon name="clear" size={16} />
            </button>
          </li>
        ))}
      </ul>
    </section>
  );
}
