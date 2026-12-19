import { describe, expect, it } from 'vitest';
import { spokePoint, wheelLines } from './wheelGeometry';

// The radar wheel's geometry (spec #151 "Client-side rules"): a spoke per Life area in order,
// values 1–10 on the radius; a missing value breaks the polygon, its neighbours not joined across.

describe('spokePoint', () => {
  it('puts the first spoke straight up and goes on clockwise, 10 at the rim', () => {
    const top = spokePoint(0, 4, 10, 100);
    expect(top.x).toBeCloseTo(0);
    expect(top.y).toBeCloseTo(-100);
    const right = spokePoint(1, 4, 5, 100);
    expect(right.x).toBeCloseTo(50);
    expect(right.y).toBeCloseTo(0);
    const left = spokePoint(3, 4, 10, 100);
    expect(left.x).toBeCloseTo(-100);
    expect(left.y).toBeCloseTo(0);
  });
});

describe('wheelLines', () => {
  it('closes the polygon when every spoke has a value', () => {
    expect(wheelLines([5, 6, 7])).toEqual([{ spokes: [0, 1, 2], closed: true }]);
  });

  it('breaks at a missing value, joining its other neighbours across the end', () => {
    expect(wheelLines([5, null, 7, 8])).toEqual([{ spokes: [2, 3, 0], closed: false }]);
  });

  it('leaves a value between two missing ones as a point of its own', () => {
    expect(wheelLines([5, null, 7, null])).toEqual([
      { spokes: [0], closed: false },
      { spokes: [2], closed: false },
    ]);
  });

  it('draws nothing without a value', () => {
    expect(wheelLines([null, null])).toEqual([]);
    expect(wheelLines([])).toEqual([]);
  });
});
