import { ROW_FRAME } from './GroupedSection';

interface GoalProgressBarProps {
  /** Already translated; names the bar for assistive technology (the Goal's name). */
  label: string;
  /** How far the Goal is, 0–100; left out for a Goal without progress: the track is empty. */
  progress?: number;
  /** How far through the Goal's year we are, 0–100: where the year marker stands. */
  yearMarker: number;
  /** Already translated; what assistive technology reads («42 %, прошло 44 % года»). */
  valueText: string;
  /** A row of its own in a `GroupedSection` (the Goal page), not inside another row (the hub). */
  row?: boolean;
}

/**
 * A Goal's progress bar (spec #151): the progress filled in the accent colour on a grey track,
 * and the year marker, a short upright line across the track at how far through the year we
 * are, so the Member sees whether the Goal keeps pace with the year. A `progressbar` for
 * assistive technology, with no value for a Goal without progress.
 */
export function GoalProgressBar({
  label,
  progress,
  yearMarker,
  valueText,
  row = false,
}: GoalProgressBarProps) {
  const bar = (
    <span
      role="progressbar"
      aria-label={label}
      aria-valuemin={0}
      aria-valuemax={100}
      aria-valuenow={progress}
      aria-valuetext={valueText}
      className="relative my-1 block h-3 w-full py-0.5"
    >
      <span className="block h-2 w-full overflow-hidden rounded-full bg-fill">
        {progress !== undefined && (
          <span
            className="block h-full rounded-full bg-accent"
            style={{ width: `${String(progress)}%` }}
          />
        )}
      </span>
      <span
        className="absolute top-0 block h-3 w-0.5 -translate-x-1/2 rounded-full bg-label"
        style={{ left: `${String(yearMarker)}%` }}
      />
    </span>
  );
  return row ? <div className={`${ROW_FRAME} flex items-center py-3`}>{bar}</div> : bar;
}
