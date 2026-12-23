import { Icon } from './Icon';

/** The circle of a checkbox: an empty ring, or filled with a white check when `checked`. */
export function TickCircle({ checked }: { checked: boolean }) {
  return (
    <span
      aria-hidden="true"
      className={
        'flex size-5.5 items-center justify-center rounded-full transition-colors ' +
        'duration-100 pointer-fine:size-5 ' +
        (checked
          ? 'bg-accent-fill text-on-accent'
          : 'border-[1.5px] border-secondary-label bg-transparent')
      }
    >
      {checked && <Icon name="check" size={14} />}
    </span>
  );
}
