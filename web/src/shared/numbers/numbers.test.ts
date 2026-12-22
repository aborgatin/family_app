import { describe, expect, it } from 'vitest';
import { parseDecimal } from '.';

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
