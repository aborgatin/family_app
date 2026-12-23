import { useId } from 'react';
import { CONTROL_FOCUS } from './fieldFocus';
import { ROW_FRAME } from './GroupedSection';
import { Icon, type IconName } from './Icon';

interface StepperRowProps {
  /** Already translated; at the left, names the group («Порции»). */
  label: string;
  value: number;
  min: number;
  max: number;
  onChange: (value: number) => void;
  /** Already translated names of − and + («Меньше порций», «Больше порций»). */
  lessLabel: string;
  moreLabel: string;
}

/**
 * A small whole number changed by one at a time, as a row of a `GroupedSection`: the label at the
 * left, − the number + at the right. − is disabled at `min` and + at `max`. The new number is read
 * out by assistive technology.
 */
export function StepperRow({
  label,
  value,
  min,
  max,
  onChange,
  lessLabel,
  moreLabel,
}: StepperRowProps) {
  const labelId = useId();
  const step = (name: string, icon: IconName, by: number, disabled: boolean) => (
    <button
      type="button"
      aria-label={name}
      disabled={disabled}
      onClick={() => {
        onChange(value + by);
      }}
      className={
        'group flex cursor-pointer items-center justify-center rounded-full pointer-coarse:size-11 ' +
        `pointer-fine:size-8 disabled:cursor-default disabled:opacity-40 ${CONTROL_FOCUS}`
      }
    >
      <span className="flex size-8 items-center justify-center rounded-full bg-fill text-accent group-active:opacity-60 pointer-fine:size-7">
        <Icon name={icon} size={18} />
      </span>
    </button>
  );
  return (
    <div
      role="group"
      aria-labelledby={labelId}
      className={`${ROW_FRAME} flex items-center justify-between gap-3 pointer-coarse:pr-2.5`}
    >
      <span id={labelId}>{label}</span>
      <span className="flex items-center gap-1">
        {step(lessLabel, 'minus', -1, value <= min)}
        <output className="min-w-8 text-center font-semibold tabular-nums">{value}</output>
        {step(moreLabel, 'add', 1, value >= max)}
      </span>
    </div>
  );
}
