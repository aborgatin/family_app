import { describe, expect, it } from 'vitest';
import { defaultReviewMonth } from './reviewMonth';

// The Monthly review's month by default (spec #151 "Client-side rules"): in days 1–7 the previous
// month if it has no Area rating, otherwise the current month.

describe('defaultReviewMonth', () => {
  it('is the previous month in the first seven days while it has no rating', () => {
    expect(defaultReviewMonth(new Date(2026, 11, 1, 9), new Set())).toBe('2026-11');
    expect(defaultReviewMonth(new Date(2026, 11, 7, 23, 59), new Set(['2026-12']))).toBe('2026-11');
  });

  it('is the current month in the first seven days once the previous one has a rating', () => {
    expect(defaultReviewMonth(new Date(2026, 11, 3), new Set(['2026-11']))).toBe('2026-12');
  });

  it('is the current month from the 8th', () => {
    expect(defaultReviewMonth(new Date(2026, 11, 8, 0, 1), new Set())).toBe('2026-12');
    expect(defaultReviewMonth(new Date(2026, 11, 31), new Set())).toBe('2026-12');
  });

  it('goes back across a year boundary in January', () => {
    expect(defaultReviewMonth(new Date(2027, 0, 2), new Set())).toBe('2026-12');
  });
});
