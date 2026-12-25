import { act } from '@testing-library/react';
import userEvent, { type UserEvent } from '@testing-library/user-event';
import { vi } from 'vitest';

/**
 * Fakes `setTimeout` and `Date`, which still move on by themselves, from `now` if given. The test
 * file puts the real ones back: `afterEach` with `vi.useRealTimers()`.
 */
export function fakeTime(now?: Date) {
  vi.useFakeTimers({
    toFake: ['setTimeout', 'clearTimeout', 'Date'],
    shouldAdvanceTime: true,
    ...(now !== undefined && { now }),
  });
}

/** A Member whose taps and keys move the fake `setTimeout` on, instead of waiting for it forever. */
export function fakeTimeUser(): UserEvent {
  return userEvent.setup({ advanceTimers: vi.advanceTimersByTime });
}

/** Lets `ms` of the fake time pass, with what the app does meanwhile. */
export function pass(ms: number): Promise<unknown> {
  return act(() => vi.advanceTimersByTimeAsync(ms));
}
