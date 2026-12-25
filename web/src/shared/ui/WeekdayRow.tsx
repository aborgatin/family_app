import { useId } from 'react';
import { useTranslation } from 'react-i18next';
import { ROW_FRAME, useSectionRow } from './GroupedSection';

const WEEKDAYS = [
  { number: 1, key: 'monday' },
  { number: 2, key: 'tuesday' },
  { number: 3, key: 'wednesday' },
  { number: 4, key: 'thursday' },
  { number: 5, key: 'friday' },
  { number: 6, key: 'saturday' },
  { number: 7, key: 'sunday' },
] as const;

/** A day of the week by its ISO number, Monday (1) to Sunday (7). */
export type Weekday = (typeof WEEKDAYS)[number]['number'];

interface WeekdayRowProps {
  /** Already translated; names the days for assistive technology only («Дни недели»). */
  label: string;
  /** Names the row for the group footer's messages (`SectionMessage.row`). */
  name: string;
  /** The chosen days; may be none. */
  value: readonly Weekday[];
  /** Called with all the chosen days, Monday first. */
  onChange: (value: Weekday[]) => void;
}

/**
 * Any number of weekdays, none included, as a row of a GroupedSection: «Пн» to «Вс», each a toggle
 * button, filled in the accent colour while chosen. The group's header says what they are for.
 */
export function WeekdayRow({ label, name, value, onChange }: WeekdayRowProps) {
  const { t } = useTranslation();
  const labelId = useId();
  const { describedBy } = useSectionRow(name);
  return (
    <div
      role="group"
      aria-labelledby={labelId}
      aria-describedby={describedBy}
      className={`${ROW_FRAME} px-2! py-1`}
    >
      <span id={labelId} className="sr-only">
        {label}
      </span>
      <div className="grid grid-cols-7">
        {WEEKDAYS.map(({ number, key }) => {
          const chosen = value.includes(number);
          return (
            <button
              key={key}
              type="button"
              aria-label={t(`ui.weekdays.${key}`)}
              aria-pressed={chosen}
              onClick={() => {
                onChange(
                  WEEKDAYS.map((day) => day.number).filter(
                    (day) => value.includes(day) !== (day === number),
                  ),
                );
              }}
              className={
                'group flex min-w-0 cursor-pointer items-center justify-center rounded-lg select-none ' +
                'pointer-coarse:min-h-11 pointer-fine:min-h-8 focus-visible:outline-2 ' +
                'focus-visible:outline-offset-[-2px] focus-visible:outline-accent'
              }
            >
              <span
                className={
                  'flex size-9 items-center justify-center rounded-full text-subhead ' +
                  'transition-colors duration-100 group-active:opacity-60 pointer-fine:size-7 ' +
                  'pointer-fine:text-footnote ' +
                  (chosen ? 'bg-accent-fill font-semibold text-on-accent' : 'bg-fill text-label')
                }
              >
                {t(`ui.weekdaysShort.${key}`)}
              </span>
            </button>
          );
        })}
      </div>
    </div>
  );
}
