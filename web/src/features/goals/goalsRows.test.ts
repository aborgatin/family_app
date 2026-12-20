import { describe, expect, it } from 'vitest';
import { nameBasedId } from '@/shared/sync';
import { areaRatingId, checkInId, monthlyReviewId } from './goalsRows';
import cases from './cases/nameBasedId.json';

// The name-based ids (sync.md "Client UUIDs"): UUID v5 (RFC 9562), the ids Python's `uuid.uuid5`
// gives. The server's port runs the same case file (spec #167 "Java ports").

describe('nameBasedId', () => {
  it.each(cases.nameBasedId)('$name', ({ namespace, text, id }) => {
    expect(nameBasedId(namespace, text)).toBe(id);
  });
});

describe('areaRatingId', () => {
  it.each(cases.areaRatingId)('$name', ({ lifeAreaId, month, id }) => {
    expect(areaRatingId(lifeAreaId, month)).toBe(id);
  });
});

describe('checkInId', () => {
  it.each(cases.checkInId)('$name', ({ habitId, day, id }) => {
    expect(checkInId(habitId, day)).toBe(id);
    expect(checkInId(habitId, day)).toBe(checkInId(habitId, day));
  });
});

describe('monthlyReviewId', () => {
  it.each(cases.monthlyReviewId)('$name', ({ memberId, month, id }) => {
    expect(monthlyReviewId(memberId, month)).toBe(id);
  });
});
