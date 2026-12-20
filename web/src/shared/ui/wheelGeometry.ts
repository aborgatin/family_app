// The radar wheel's geometry (`RadarWheel`, spec #151 "Client-side rules"): pure, so it is tested
// apart from the drawing.

/** The highest value, drawn at the rim. */
export const WHEEL_MAX = 10;

export interface WheelPoint {
  x: number;
  y: number;
}

/**
 * Where `value` (0–10) lies on spoke `index` of `count`, on a wheel of `radius` centred at 0,0: the
 * first spoke points straight up, the others follow clockwise.
 */
export function spokePoint(
  index: number,
  count: number,
  value: number,
  radius: number,
): WheelPoint {
  const angle = (2 * Math.PI * index) / count - Math.PI / 2;
  const distance = (radius * value) / WHEEL_MAX;
  return { x: distance * Math.cos(angle), y: distance * Math.sin(angle) };
}

/** A piece of a month's polygon: spokes joined in this order, back to the first when `closed`. */
export interface WheelLine {
  spokes: number[];
  closed: boolean;
}

/**
 * The pieces of a month's polygon, one value per spoke (`null`: not rated). Every spoke rated: one
 * closed polygon. Otherwise each run of rated neighbours is a line of its own (a lone value a point),
 * joined across the last and first spoke when both are rated but never across an unrated one;
 * ordered by their first spoke's index.
 */
export function wheelLines(values: readonly (number | null)[]): WheelLine[] {
  const count = values.length;
  const firstGap = values.indexOf(null);
  if (firstGap === -1) {
    return count === 0 ? [] : [{ spokes: values.map((_, index) => index), closed: true }];
  }
  const lines: WheelLine[] = [];
  let run: number[] = [];
  // Start right after a gap, so a run across the end stays in one piece.
  for (let step = 1; step <= count; step++) {
    const index = (firstGap + step) % count;
    if (values[index] === null) {
      if (run.length > 0) lines.push({ spokes: run, closed: false });
      run = [];
    } else {
      run.push(index);
    }
  }
  return lines.sort((a, b) => (a.spokes[0] ?? 0) - (b.spokes[0] ?? 0));
}
