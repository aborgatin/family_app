import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';
import { backoff } from '.';

beforeEach(() => {
  vi.useFakeTimers();
});

afterEach(() => {
  vi.useRealTimers();
});

/** How long the next planned try waits; `undefined` when none is planned. */
function waited(again: ReturnType<typeof vi.fn>): number | undefined {
  const before = Date.now();
  again.mockClear();
  vi.runOnlyPendingTimers();
  return again.mock.calls.length === 0 ? undefined : Date.now() - before;
}

describe('backoff', () => {
  it('waits twice as long after each failure, up to the last wait', () => {
    const again = vi.fn();
    const retry = backoff(1000, 5000);

    const waits = [1, 2, 3, 4, 5].map(() => {
      retry.failed(again);
      return waited(again);
    });

    expect(waits).toEqual([1000, 2000, 4000, 5000, 5000]);
  });

  it('starts over with the first wait once it worked', () => {
    const again = vi.fn();
    const retry = backoff(1000, 5000);
    retry.failed(again);
    retry.failed(again);

    retry.worked();
    retry.failed(again);

    expect(waited(again)).toBe(1000);
  });

  it('plans one try at a time', () => {
    const again = vi.fn();
    const retry = backoff(1000, 5000);
    retry.failed(again);
    retry.failed(again);

    vi.advanceTimersByTime(10_000);

    expect(again).toHaveBeenCalledOnce();
  });

  it('forgets the planned try when cancelled, but not how long to wait', () => {
    const again = vi.fn();
    const retry = backoff(1000, 5000);
    retry.failed(again);

    retry.cancel();

    expect(waited(again)).toBeUndefined();
    retry.failed(again);
    expect(waited(again)).toBe(2000);
  });
});
