import { ROW_FRAME } from './GroupedSection';

interface ProgressRowProps {
  /** Already translated: what is going on («Загружаем видео»); names the bar. */
  label: string;
  /** How much of it is done, from 0 to 1. */
  part: number;
}

/**
 * How far something the Member waits for is, as a row of a `GroupedSection`: what it is, its per
 * cent and a bar. A `progressbar` for assistive technology.
 */
export function ProgressRow({ label, part }: ProgressRowProps) {
  const percent = Math.round(Math.min(1, Math.max(0, part)) * 100);
  return (
    <div className={`${ROW_FRAME} flex flex-col gap-2 py-3`}>
      <span className="flex justify-between gap-3 text-body">
        <span className="min-w-0 truncate">{label}</span>
        <span aria-hidden="true" className="shrink-0 text-secondary-label tabular-nums">
          {percent} %
        </span>
      </span>
      <span
        role="progressbar"
        aria-label={label}
        aria-valuemin={0}
        aria-valuemax={100}
        aria-valuenow={percent}
        className="block h-1.5 w-full overflow-hidden rounded-full bg-fill"
      >
        <span
          className="block h-full rounded-full bg-accent"
          style={{ width: `${String(percent)}%` }}
        />
      </span>
    </div>
  );
}
