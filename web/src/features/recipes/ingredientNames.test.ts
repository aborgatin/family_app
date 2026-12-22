import { describe, expect, it } from 'vitest';
import { ingredientKey } from './ingredientNames';

describe('ingredientKey', () => {
  it.each([
    ['Лук', 'лук'],
    ['  Лук ', 'лук'],
    ['Свёкла', 'свекла'],
    ['СВЁКЛА', 'Свекла'],
    // ё typed as е with a combining diaeresis, as some keyboards and sites write it.
    ['Све\u0308кла', 'свекла'],
  ])('is the same for «%s» and «%s»', (one, other) => {
    expect(ingredientKey(one)).toBe(ingredientKey(other));
  });

  it.each([
    ['Лук', 'Лук-порей'],
    ['Рис', 'Ирис'],
    // й is a letter of its own, not и.
    ['Чай', 'Чаи'],
  ])('differs for «%s» and «%s»', (one, other) => {
    expect(ingredientKey(one)).not.toBe(ingredientKey(other));
  });
});
