interface DefaultCoverProps {
  /** Any stable text of what it stands for (its id): the same one always gets the same picture. */
  seed: string;
}

/**
 * The picture of a Recipe without a cover of its own: a plate from above between a fork and a
 * knife, on a warm, green or blue ground, with soup, fried eggs or a salad on it, chosen by `seed`,
 * so a grid of them isn't one picture repeated. Fills its frame (`PictureCard`, `CoverHeader`),
 * whatever its shape. Decoration: whoever shows it names the Recipe.
 */
export function DefaultCover({ seed }: DefaultCoverProps) {
  const { ground, Food } = PICTURES[pick(seed)] ?? PICTURES[0];
  return (
    <span className={`flex size-full bg-linear-to-br ${ground}`}>
      <svg aria-hidden="true" focusable="false" viewBox="0 0 200 200" className="size-full">
        <Fork />
        <Knife />
        <circle cx="100" cy="104" r="58" className="fill-cover-shadow" />
        <circle cx="100" cy="100" r="58" className="fill-cover-plate" />
        <circle cx="100" cy="100" r="43" className="fill-cover-plate-well" />
        <Food />
      </svg>
    </span>
  );
}

/** A number from `seed`, spread evenly over the pictures. */
function pick(seed: string): number {
  let hash = 0;
  for (const char of seed) hash = (hash * 31 + (char.codePointAt(0) ?? 0)) >>> 0;
  return hash % PICTURES.length;
}

const PICTURES = [
  { ground: 'from-cover-warm to-cover-warm-end', Food: Soup },
  { ground: 'from-cover-blue to-cover-blue-end', Food: Eggs },
  { ground: 'from-cover-green to-cover-green-end', Food: Salad },
] as const;

function Fork() {
  return (
    <g className="fill-none stroke-cover-cutlery" strokeWidth="4" strokeLinecap="round">
      <path d="M17 62v20a8 8 0 0 0 16 0V62M25 62v80" />
    </g>
  );
}

function Knife() {
  return (
    <g className="fill-cover-cutlery">
      <path d="M173 60c9 6 12 24 10 44h-10z" />
      <rect x="173" y="100" width="4.5" height="44" rx="2.2" />
    </g>
  );
}

/** A leaf 16 long pointing up from its foot, to turn and place with `transform`. */
const LEAF = 'M0 0C-7-4-7-12 0-17C7-12 7-4 0 0Z';

function Soup() {
  return (
    <>
      <circle cx="100" cy="100" r="37" className="fill-cover-tomato" />
      <circle cx="100" cy="100" r="31" className="fill-cover-tomato-light" />
      <path
        d="M86 104c-5-10 6-19 15-15s7 15-1 15-8-8-2-9"
        className="fill-none stroke-cover-cream"
        strokeWidth="6"
        strokeLinecap="round"
      />
      <g className="fill-cover-leaf">
        <path d={LEAF} transform="translate(114 118) rotate(40)" />
        <path d={LEAF} transform="translate(114 118) rotate(-35) scale(.8)" />
        <circle cx="84" cy="116" r="2.6" />
        <circle cx="121" cy="92" r="2.6" />
        <circle cx="94" cy="80" r="2.2" />
      </g>
    </>
  );
}

function Eggs() {
  return (
    <>
      <path
        d="M69 92c1-15 18-20 29-13 7-8 24-6 29 5 5 10-1 19-5 23 1 13-11 22-24 18-8 5-23 1-25-10-7-5-7-16-4-23z"
        className="fill-cover-cream"
      />
      <circle cx="88" cy="95" r="10" className="fill-cover-yolk" />
      <circle cx="110" cy="108" r="10" className="fill-cover-yolk" />
      <g className="fill-cover-plate" opacity=".6">
        <circle cx="85" cy="92" r="2.5" />
        <circle cx="107" cy="105" r="2.5" />
      </g>
      <g className="fill-cover-leaf">
        <path d={LEAF} transform="translate(120 82) rotate(50) scale(.9)" />
        <path d={LEAF} transform="translate(120 82) rotate(5) scale(.7)" />
      </g>
    </>
  );
}

function Salad() {
  return (
    <>
      <g className="fill-cover-leaf">
        {[0, 52, 103, 155, 206, 258, 309].map((turn) => (
          <path
            key={turn}
            d={LEAF}
            transform={`translate(100 100) rotate(${String(turn)}) translate(0 -8) scale(1.6)`}
          />
        ))}
      </g>
      <g className="fill-cover-leaf-light">
        {[26, 98, 170, 242, 314].map((turn) => (
          <path
            key={turn}
            d={LEAF}
            transform={`translate(100 100) rotate(${String(turn)}) scale(1.5)`}
          />
        ))}
      </g>
      {[
        [86, 88],
        [116, 96],
        [95, 117],
      ].map(([x, y]) => (
        <g key={x} transform={`translate(${String(x)} ${String(y)})`}>
          <circle r="9.5" className="fill-cover-tomato" />
          <circle r="7" className="fill-cover-tomato-light" />
          <g className="fill-cover-cream">
            <circle cx="0" cy="-3.6" r="1.2" />
            <circle cx="3.2" cy="2" r="1.2" />
            <circle cx="-3.2" cy="2" r="1.2" />
          </g>
        </g>
      ))}
    </>
  );
}
