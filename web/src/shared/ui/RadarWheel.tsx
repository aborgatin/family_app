import { ROW_FRAME } from './GroupedSection';
import { spokePoint, wheelLines, WHEEL_MAX, type WheelPoint } from './wheelGeometry';

/** The wheel's radius in the drawing's units; the names sit outside it. */
const RADIUS = 100;
/** Where a spoke's name is centred, past the rim. */
const NAME_RADIUS = 116;
/** Names longer than this go on two lines, split at the space nearest their middle. */
const LINE_LENGTH = 11;

interface RadarWheelProps {
  /** Already translated; names the drawing (an image) for assistive technology. */
  label: string;
  /** The spokes' names, in order: the first points straight up, the rest follow clockwise. */
  spokes: readonly string[];
  /** The latest month's value per spoke (1–10, `null`: none), drawn solid and filled. */
  latest: readonly (number | null)[];
  /** The month before's value per spoke, drawn dashed under it. */
  previous?: readonly (number | null)[];
  /**
   * Already translated; the months shown, under the wheel, each beside a sample of its line (the
   * legend): `latest` solid, `previous` dashed.
   */
  legend?: { latest: string; previous?: string };
  /** Already translated; the line under the wheel without a `legend` («Оценок пока нет»). */
  caption?: string;
}

/**
 * A radar wheel (spec #151): a spoke per name with values 1–10 on the radius, the latest month a
 * solid filled polygon over the month before a dashed one. A spoke without a value breaks its
 * month's polygon: its neighbours are not joined across it (`wheelLines`). SVG in theme colours,
 * so it follows light and dark. A row of a `GroupedSection`, the whole cell wide, with the
 * `legend` (or the `caption`) under the wheel; without spokes only that.
 */
export function RadarWheel({ label, spokes, latest, previous, legend, caption }: RadarWheelProps) {
  const count = spokes.length;
  const at = (index: number, value: number) => spokePoint(index, count, value, RADIUS);
  return (
    <div className={`${ROW_FRAME} flex flex-col items-center gap-1 py-3`}>
      {count > 0 && (
        <svg
          role="img"
          aria-label={label}
          viewBox="-190 -140 380 280"
          className="block h-auto w-full max-w-md"
        >
          {[2, 4, 6, 8, WHEEL_MAX].map((ring) => (
            <polygon
              key={ring}
              points={points(spokes.map((_, index) => at(index, ring)))}
              className="fill-none stroke-separator"
              strokeWidth={ring === WHEEL_MAX ? 1 : 0.5}
            />
          ))}
          {spokes.map((name, index) => {
            const end = at(index, WHEEL_MAX);
            return (
              <line
                key={name + String(index)}
                x1={0}
                y1={0}
                x2={end.x}
                y2={end.y}
                className="stroke-separator"
                strokeWidth={0.5}
              />
            );
          })}
          {previous !== undefined && <Month values={previous} at={at} dashed />}
          <Month values={latest} at={at} />
          {spokes.map((name, index) => (
            <SpokeName
              key={name + String(index)}
              name={name}
              at={spokePoint(index, count, WHEEL_MAX, NAME_RADIUS)}
            />
          ))}
        </svg>
      )}
      {legend !== undefined ? (
        <p className="flex flex-wrap justify-center gap-x-4 text-subhead text-secondary-label">
          <LegendItem name={legend.latest} />
          {legend.previous !== undefined && <LegendItem name={legend.previous} dashed />}
        </p>
      ) : (
        caption !== undefined && <p className="text-subhead text-secondary-label">{caption}</p>
      )}
    </div>
  );
}

/** A month's name beside a short sample of its line: solid, or `dashed`. */
function LegendItem({ name, dashed = false }: { name: string; dashed?: boolean }) {
  return (
    <span className="inline-flex items-center gap-1.5">
      <svg aria-hidden="true" width={18} height={6} viewBox="0 0 18 6">
        <line x1={1} y1={3} x2={17} y2={3} {...lineLook(dashed)} strokeLinecap="round" />
      </svg>
      {name}
    </span>
  );
}

/** A month's line: the latest a 2px `accent` line, the month before a dashed `secondary-label` one. */
function lineLook(dashed: boolean) {
  return {
    className: dashed ? 'stroke-secondary-label' : 'stroke-accent',
    strokeWidth: dashed ? 1.5 : 2,
    strokeDasharray: dashed ? '5 4' : undefined,
  };
}

function Month({
  values,
  at,
  dashed = false,
}: {
  values: readonly (number | null)[];
  at: (index: number, value: number) => WheelPoint;
  dashed?: boolean;
}) {
  const look = lineLook(dashed);
  const fill = dashed ? 'fill-none' : 'fill-accent';
  return wheelLines(values).map(({ spokes, closed }) => {
    const corners = spokes.map((index) => at(index, values[index] ?? 0));
    const key = `${dashed ? 'previous' : 'latest'}-${String(spokes[0])}`;
    const [only] = corners;
    if (corners.length === 1 && only !== undefined) {
      return (
        <circle
          key={key}
          cx={only.x}
          cy={only.y}
          r={3}
          className={`${look.className} ${fill}`}
          strokeWidth={1.5}
        />
      );
    }
    const Shape = closed ? 'polygon' : 'polyline';
    return (
      <Shape
        key={key}
        points={points(corners)}
        {...look}
        className={`${look.className} ${closed ? fill : 'fill-none'}`}
        fillOpacity={closed && !dashed ? 0.15 : undefined}
        strokeLinejoin="round"
        strokeLinecap="round"
      />
    );
  });
}

function SpokeName({ name, at }: { name: string; at: WheelPoint }) {
  const anchor = Math.abs(at.x) < 1 ? 'middle' : at.x > 0 ? 'start' : 'end';
  const lines = nameLines(name);
  // Above the wheel the name grows upwards, below it downwards, beside it around the spoke's end.
  const shift = at.y < -1 ? -(lines.length - 1) : at.y > 1 ? 0.7 : 0.35 - (lines.length - 1) / 2;
  return (
    <text x={at.x} y={at.y} textAnchor={anchor} className="fill-secondary-label" fontSize={12}>
      {lines.map((line, index) => (
        <tspan key={line} x={at.x} dy={index === 0 ? `${String(shift * 1.15)}em` : '1.15em'}>
          {line}
        </tspan>
      ))}
    </text>
  );
}

/** A name on one line, or on two split at the space nearest its middle when it is long. */
function nameLines(name: string): string[] {
  if (name.length <= LINE_LENGTH) return [name];
  const middle = name.length / 2;
  let split = -1;
  for (let index = name.indexOf(' '); index !== -1; index = name.indexOf(' ', index + 1)) {
    if (split === -1 || Math.abs(index - middle) < Math.abs(split - middle)) split = index;
  }
  return split === -1 ? [name] : [name.slice(0, split), name.slice(split + 1)];
}

function points(corners: readonly WheelPoint[]): string {
  return corners.map(({ x, y }) => `${x.toFixed(1)},${y.toFixed(1)}`).join(' ');
}
