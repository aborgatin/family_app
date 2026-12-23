/** One thing tried again later while it fails, waiting twice as long after each failure. */
export interface Backoff {
  /** It failed: tries `again` after the next wait, instead of any planned before. */
  failed: (again: () => void) => void;
  /** It worked: the next failure waits the first wait again. */
  worked: () => void;
  /** Forgets the planned try, keeping how long to wait: it is being tried now, or no more. */
  cancel: () => void;
}

/** A `Backoff` from `firstMs`, doubling up to `lastMs`. */
export function backoff(firstMs: number, lastMs: number): Backoff {
  let delay = 0;
  let timer: ReturnType<typeof setTimeout> | undefined;
  return {
    failed(again) {
      delay = delay === 0 ? firstMs : Math.min(delay * 2, lastMs);
      clearTimeout(timer);
      timer = setTimeout(again, delay);
    },
    worked() {
      delay = 0;
    },
    cancel() {
      clearTimeout(timer);
    },
  };
}
