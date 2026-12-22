import { describe, expect, it } from 'vitest';
import cases from './cases/ingredientNames.json';
import { ingredientKey } from './ingredientNames';

// The case file is the server's too (`lists.ItemNamesTest`): both sides follow one rule.

describe('ingredientKey', () => {
  it.each(cases.same)('is the same in spite of $name', ({ one, other }) => {
    expect(ingredientKey(one)).toBe(ingredientKey(other));
  });

  it.each(cases.different)('tells apart $name', ({ one, other }) => {
    expect(ingredientKey(one)).not.toBe(ingredientKey(other));
  });
});
