import { describe, expect, it } from 'vitest';
import { amountFor } from './amounts';

// The servings stepper's arithmetic (spec #218, #252): whole things to halves, grams and
// millilitres to whole numbers.

const NO_BREAK = '\u00a0';

/** What `amount` `unit` for `stored` servings reads as for `shown`. */
function shownFor(amount: number, unit: string | null, stored: number, shown: number) {
  return amountFor({ amount, unit }, { stored, shown });
}

describe('amountFor', () => {
  it.each([
    // Whole things, spoons and glasses: halves.
    [6, null, 4, 5, '7,5'],
    [6, null, 4, 3, '4,5'],
    [2, 'шт', 4, 3, '1,5 шт'],
    [1, 'шт', 4, 5, '1,5 шт'],
    [1, 'шт', 3, 4, '1,5 шт'],
    [3, 'ст. л.', 2, 4, '6 ст. л.'],
    [1, 'пучок', 8, 1, '0,5 пучок'],
    // Grams and millilitres: whole numbers.
    [500, 'г', 4, 3, '375 г'],
    [100, 'г', 3, 4, '133 г'],
    [100, 'Гр.', 3, 4, '133 Гр.'],
    [250, 'мл', 4, 3, '188 мл'],
    [2, 'г', 10, 1, '1 г'],
    // Kilograms and litres: to ten grams, or halves would be far off.
    [1.5, 'кг', 4, 3, '1,13 кг'],
    [1, 'л', 3, 1, '0,33 л'],
  ])('%s %s for %s servings reads for %s as «%s»', (amount, unit, stored, shown, text) => {
    expect(shownFor(amount, unit, stored, shown)).toBe(text.replaceAll(' ', NO_BREAK));
  });

  it('shows an amount as it is stored for the stored servings, and without servings', () => {
    expect(shownFor(0.3, null, 4, 4)).toBe('0,3');
    expect(amountFor({ amount: 12.5, unit: 'г' }, undefined)).toBe(`12,5${NO_BREAK}г`);
  });

  it('is nothing without an amount, and the unit alone when there is only that', () => {
    expect(amountFor({ amount: null, unit: null }, { stored: 4, shown: 5 })).toBeUndefined();
    expect(amountFor({ amount: null, unit: 'щепотка' }, undefined)).toBe('щепотка');
  });
});
