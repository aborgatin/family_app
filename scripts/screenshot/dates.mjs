// The date a screenshot run shoots on: `--date YYYY-MM-DD`, or a route's own `date`, at 10:00 in
// the run's zone (the browser's timezoneId and the backend's TZ), from where the clock runs on.
// Without either, the real clock. shoot.mjs moves the clock; screens read it through `today()`
// (helpers.mjs). No Playwright here, so screenshot.test.mjs can load it.

/** The zone of the browser context and of the backend (its `TZ`): the installation's. */
export const ZONE = 'Europe/Berlin';
/** The time of day a dated run starts at: mid-morning, far from either midnight. */
export const SHOT_TIME = '10:00';

/** `YYYY-MM-DD` that is a real calendar day, else throws naming `what`. */
export function checkDate(value, what) {
  const m = /^(\d{4})-(\d{2})-(\d{2})$/.exec(String(value));
  const day = m && new Date(Date.UTC(+m[1], +m[2] - 1, +m[3]));
  if (!m || day.getUTCMonth() !== +m[2] - 1 || day.getUTCDate() !== +m[3])
    throw new Error(`${what}: expected a date YYYY-MM-DD, got ${JSON.stringify(value)}`);
  return value;
}

/** The wall-clock fields of the instant `ms` in `zone`. */
function fieldsIn(ms, zone) {
  const parts = new Intl.DateTimeFormat('en-GB', {
    timeZone: zone,
    hourCycle: 'h23',
    year: 'numeric',
    month: '2-digit',
    day: '2-digit',
    hour: '2-digit',
    minute: '2-digit',
    second: '2-digit',
  }).formatToParts(ms);
  return Object.fromEntries(parts.filter((p) => p.type !== 'literal').map((p) => [p.type, p.value]));
}

/** The instant (ms) when the clocks of `zone` read `date` (`YYYY-MM-DD`) at `time` (`HH:MM`). */
export function zonedInstant(date, time = SHOT_TIME, zone = ZONE) {
  const [y, mo, d] = date.split('-').map(Number);
  const [h, mi] = time.split(':').map(Number);
  const wall = Date.UTC(y, mo - 1, d, h, mi);
  let guess = wall;
  // Two rounds settle the zone's offset, also across a DST change between `wall` and the answer.
  for (let i = 0; i < 2; i++) {
    const f = fieldsIn(guess, zone);
    const shown = Date.UTC(+f.year, +f.month - 1, +f.day, +f.hour, +f.minute, +f.second);
    guess += wall - shown;
  }
  return guess;
}

/** The local date-time `YYYY-MM-DDTHH:MM:SS` of the instant `ms` in `zone`: the backend's format. */
export function localDateTime(ms, zone = ZONE) {
  const f = fieldsIn(ms, zone);
  return `${f.year}-${f.month}-${f.day}T${f.hour}:${f.minute}:${f.second}`;
}

/** `YYYY-MM-DD` of the instant `ms` in `zone`. */
export function localDate(ms, zone = ZONE) {
  return localDateTime(ms, zone).slice(0, 10);
}

/**
 * The routes in runs by date: `[{date, routes}]`, the default date's run first (`defaultDate`
 * null: the real clock), then each other date in the order its first route comes, each keeping
 * the routes' order. A route's own `date` wins over the default.
 */
export function runsByDate(routes, defaultDate = null) {
  const runs = new Map([[defaultDate, []]]);
  for (const route of routes) {
    const date = route.date ?? defaultDate;
    if (!runs.has(date)) runs.set(date, []);
    runs.get(date).push(route);
  }
  return [...runs].filter(([, list]) => list.length).map(([date, list]) => ({ date, routes: list }));
}

// ---------- the run's clock -----------------------------------------------------------------------
// A dated clock reads `start` at the real moment `anchor` and runs on; the backend's clock is set
// from it when the backend starts, and each browser context's from it when it opens.
let clock = { start: null, anchor: 0 };

/** Moves the run's clock to `date` at SHOT_TIME (null: back to the real clock). */
export function setShotDate(date) {
  clock = date ? { start: zonedInstant(date), anchor: Date.now() } : { start: null, anchor: 0 };
}

/** Now on the run's clock, in ms. */
export function shotNow() {
  return clock.start === null ? Date.now() : clock.start + (Date.now() - clock.anchor);
}

/** True when the run's clock is dated (`--date` or a route's `date`). */
export function shotClockIsDated() {
  return clock.start !== null;
}
