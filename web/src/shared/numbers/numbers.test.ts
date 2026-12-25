import { describe, expect, it } from 'vitest';
import { formatMoney, parseDecimal } from '.';

describe('parseDecimal', () => {
  it('reads a decimal comma or point, and spaces between digits', () => {
    expect(parseDecimal('85,5')).toBe(85.5);
    expect(parseDecimal(' 85.5 ')).toBe(85.5);
    expect(parseDecimal('-2')).toBe(-2);
    expect(parseDecimal('1 000')).toBe(1000);
    expect(parseDecimal('0')).toBe(0);
  });

  it('is undefined for anything else', () => {
    expect(parseDecimal('')).toBeUndefined();
    expect(parseDecimal('  ')).toBeUndefined();
    expect(parseDecimal('abc')).toBeUndefined();
    expect(parseDecimal('1,2,3')).toBeUndefined();
    expect(parseDecimal('5 км')).toBeUndefined();
  });
});

describe('formatMoney', () => {
  it('puts the currency after the sum, and shows cents only when there are any', () => {
    // No-break spaces: a sum never wraps between its digits or before its currency.
    expect(formatMoney(120, 'EUR')).toBe('120\u00a0€');
    expect(formatMoney(12500, 'RUB')).toBe('12\u00a0500\u00a0₽');
    expect(formatMoney(99.5, 'EUR')).toBe('99,50\u00a0€');
  });
});
