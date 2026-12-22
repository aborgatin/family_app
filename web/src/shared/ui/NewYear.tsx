import { createContext, useContext, type CSSProperties, type ReactNode } from 'react';

/** Whether the `Tile`s and `ChildAvatar`s here are dressed for New Year. */
const Dressed = createContext(false);

interface NewYearProps {
  /** Off, the content shows as it is. */
  on: boolean;
  children: ReactNode;
}

/**
 * The New Year look of a screen: snow falling behind its content, snow lying on every `Tile` and a
 * red hat on every `card` `ChildAvatar` in it. All decorative: hidden from screen readers, never in
 * the way of a tap.
 */
export function NewYear({ on, children }: NewYearProps) {
  return (
    <Dressed value={on}>
      {on && <Snow />}
      {children}
    </Dressed>
  );
}

/**
 * The hat on the head of a `card` `ChildAvatar` (over its initial, without a drawing), in a
 * `relative` parent; nothing outside a `NewYear` that is on.
 */
export function NewYearHat() {
  if (!useContext(Dressed)) return null;
  return (
    <svg
      aria-hidden="true"
      data-new-year-hat=""
      viewBox="0 0 100 80"
      className="pointer-events-none absolute -top-2 left-2 w-7.5 -rotate-6"
    >
      <path
        className="fill-hat"
        d="M16 58 C18 26 36 6 60 6 C80 6 92 18 95 36 L84 40 C80 32 76 29 71 29 C77 38 81 48 83 58 Z"
      />
      <g className="fill-new-year-white stroke-new-year-edge" strokeWidth="3">
        <rect x="6" y="52" width="84" height="22" rx="11" />
        <circle cx="87" cy="41" r="10.5" />
      </g>
    </svg>
  );
}

/**
 * Snow lying on the top edge of a `Tile`'s 52px square, hanging a little over it, in a `relative`
 * parent; nothing outside a `NewYear` that is on.
 */
export function SnowCap() {
  if (!useContext(Dressed)) return null;
  return (
    <svg
      aria-hidden="true"
      data-snow-cap=""
      viewBox="0 0 60 20"
      className="pointer-events-none absolute -top-1.5 -left-1 w-15 fill-new-year-white stroke-new-year-edge"
      strokeLinejoin="round"
    >
      <path d="M2 12 C2 7 7 5 12 5 C17 1 25 1 30 3.5 C36 1 44 1.5 48 5 C54 5 58 8 58 12 C58 17 52 18 50 14 C48 11 45 11 43 13 C41 16 37 16 35 13 C33 11 30 11 28 13 C25 19 19 19 17 14 C15 12 13 12 11 14 C8 18 2 17 2 12 Z" />
    </svg>
  );
}

/** One flake: its place across the window, its size, how long it falls and where it starts. */
interface Flake {
  left: number;
  size: number;
  seconds: number;
  delay: number;
}

// Spread by fixed steps, not at random, so a render never moves them. The negative delay starts
// each one part of the way down: it is snowing already when the screen opens.
const FLAKES: Flake[] = Array.from({ length: 18 }, (_, i) => {
  const seconds = 14 + ((i * 5) % 11);
  return {
    left: (i * 37 + 4) % 100,
    size: 10 + ((i * 7) % 9),
    seconds,
    delay: -((i * 0.29) % 1) * seconds,
  };
});

/** Slow, sparse snow over the window, behind the content; none with reduced motion. */
function Snow() {
  return (
    <div
      aria-hidden="true"
      data-snow=""
      className="pointer-events-none fixed inset-0 -z-10 overflow-hidden motion-reduce:hidden"
    >
      {FLAKES.map(({ left, size, seconds, delay }) => (
        <svg
          key={left}
          viewBox="0 0 24 24"
          className="absolute top-0 animate-snow-fall fill-none stroke-snow"
          strokeWidth="2"
          strokeLinecap="round"
          style={
            {
              left: `${String(left)}%`,
              width: size,
              height: size,
              animationDuration: `${String(seconds)}s`,
              animationDelay: `${String(delay)}s`,
            } satisfies CSSProperties
          }
        >
          {[0, 60, 120].map((angle) => (
            <path
              key={angle}
              transform={`rotate(${String(angle)} 12 12)`}
              d="M12 2 V22 M9 4 L12 7 L15 4 M9 20 L12 17 L15 20"
            />
          ))}
        </svg>
      ))}
    </div>
  );
}
