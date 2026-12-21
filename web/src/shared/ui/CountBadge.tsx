interface CountBadgeProps {
  /** How many, above 0: its holder leaves it out at 0 (a `Tile` does). */
  count: number;
  /** Already translated, what the number counts, read instead of the bare number («ждут вашего ответа: 2»). */
  label: string;
}

/**
 * A red circle with a white number, iOS app-badge style, in the corner of a `Tile`: how many things
 * wait on the Member. `destructive-fill` with `on-accent` (checked in `theme.test.ts`); a `cell`
 * ring keeps it apart from the square under it. Over 99 it reads «99+».
 */
export function CountBadge({ count, label }: CountBadgeProps) {
  return (
    <span
      className={
        'inline-flex h-5 min-w-5 items-center justify-center rounded-full px-1.5 ' +
        'bg-destructive-fill text-caption font-semibold text-on-accent tabular-nums ring-2 ring-cell'
      }
    >
      <span aria-hidden="true">{count > 99 ? '99+' : count}</span>
      <span className="sr-only">{label}</span>
    </span>
  );
}
