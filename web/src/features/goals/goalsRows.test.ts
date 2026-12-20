import { describe, expect, it } from 'vitest';
import { checkInId } from './goalsRows';

// UUID v5 (RFC 9562): the ids Python's `uuid.uuid5(habitId, day)` gives.
describe('checkInId', () => {
  const jogging = '4ab10000-0000-4000-8000-000000000001';

  it('is the UUID v5 of the day in the Habit’s id, the same every time', () => {
    expect(checkInId(jogging, '2026-12-10')).toBe('06f54217-69c3-5438-8178-25deb900269c');
    expect(checkInId(jogging, '2026-12-10')).toBe(checkInId(jogging, '2026-12-10'));
  });

  it('differs from day to day', () => {
    expect(checkInId(jogging, '2026-12-09')).toBe('b3e93491-bcce-557d-8bd1-d3c49f4d602e');
  });
});
