// Steps and init scripts shared by screen configs (screens.mjs). A step is `async (page, ctx)`;
// ctx carries the variant's options (hasTouch, isMobile, viewport, colorScheme).
import { shotNow } from './dates.mjs';

/**
 * Now on the run's clock, as a Date: `--date` or the route's own `date` at 10:00 Europe/Berlin and
 * running on, else the real now. Call it inside a step, not at module load, so a route's own
 * `date` applies (at load it is the `--date` one).
 */
export const today = () => new Date(shotNow());

/** `text` as it goes between the quotes of an SQL string. */
export const sqlEscaped = (text) => text.replaceAll("'", "''");

/** Init script: every fetch whose URL contains `part` never settles (a loading state). */
export const hang = (part) =>
  `const f = window.fetch; window.fetch = (i, o) => String(i && i.url ? i.url : i).includes('${part}') ? new Promise(() => {}) : f(i, o);`;

/** Init script: every fetch whose URL contains `part` fails like a lost network (an error state). */
export const failFetch = (part) =>
  `const f = window.fetch; window.fetch = (i, o) => String(i && i.url ? i.url : i).includes('${part}') ? Promise.reject(new TypeError('Failed to fetch')) : f(i, o);`;

/**
 * Init script: every fetch whose URL contains `part` answers `200` with `body` as JSON (a state the
 * seed lacks, e.g. `answerFetch('/api/announcements', [])`: no Announcements yet).
 */
export const answerFetch = (part, body) =>
  `const f = window.fetch; window.fetch = (i, o) => String(i && i.url ? i.url : i).includes('${part}') ? Promise.resolve(new Response(${JSON.stringify(JSON.stringify(body))}, { status: 200, headers: { 'Content-Type': 'application/json' } })) : f(i, o);`;

/**
 * A step connecting Анна's Assistants straight in the database (no screen makes a connection: it
 * takes an Assistant's OAuth flow), then reloading. `connections` are `{client, called, medical?}`:
 * the seed's registered client by name (`claudeai`, `ChatGPT`, `Claude Code (family)`, `Codex`), its
 * last call to /mcp, minutes before the run's now, or `null` for none yet, and its Medical
 * permissions: `true` to read Medical cards (the `medical` scope), `'write'` to read and write them
 * (`medical_write` too). For an `isolate` route.
 */
export const connectAssistants =
  (...connections) =>
  async (page, { sql }) => {
    const now = today().getTime();
    const at = (minutes) => `'${new Date(now + minutes * 60_000).toISOString()}'`;
    const statements = connections.map(({ client, called, medical = false }, i) => {
      const id = `shot-connection-${i}`;
      const name = sqlEscaped(client);
      const scopes =
        medical === 'write'
          ? 'family,medical,medical_write,offline_access'
          : medical
            ? 'family,medical,offline_access'
            : 'family,offline_access';
      return `
        INSERT INTO oauth2_authorization (id, registered_client_id, principal_name,
          authorization_grant_type, authorized_scopes, access_token_value, access_token_issued_at,
          access_token_expires_at, refresh_token_value, refresh_token_expires_at)
        SELECT '${id}', c.id, m.id::text, 'authorization_code', '${scopes}', '${id}-access', ${at(0)},
          ${at(60)}, '${id}-refresh', ${at(90 * 24 * 60)}
        FROM oauth2_registered_client c, member m
        WHERE c.client_name = '${name}' AND m.email = 'anna@example.com';
        ${called === null ? '' : `INSERT INTO assistant_call VALUES ('${id}', ${at(-called)});`}`;
    });
    await sql(statements.join('\n'));
    await page.reload();
  };

/**
 * A step logging Анна's Assistant actions straight in the database (only an Assistant's tool call
 * writes one), then reloading. `actions` are `{assistant, ago, summary}` (the Assistant's code,
 * minutes before the run's now, the sentence) and what the row opens, one of: `list`, the seed's List
 * by name; `child`, the seed's Child by name, whose Medical card it is (an Assistant import, #179);
 * `path`, the app's path (`/recipes`, an import of Recipes, or a Recipe's own, #254; a Folder's or a
 * Link's, #265). For an `isolate` route.
 */
export const logAssistantActions =
  (...actions) =>
  async (page, { sql }) => {
    const now = today().getTime();
    const statements = actions.map(({ assistant, ago, summary, list, child, path }) => {
      const at = `'${new Date(now - ago * 60_000).toISOString()}'`;
      const text = sqlEscaped(summary);
      if (path !== undefined) {
        const url = sqlEscaped(`https://family.example.com${path}`);
        return `
        INSERT INTO assistant_action (id, member_id, assistant, at, tool, summary, target, url)
        SELECT gen_random_uuid(), m.id, '${assistant}', ${at}, 'create_recipe', '${text}',
          'recipe:shot', '${url}'
        FROM member m WHERE m.email = 'anna@example.com';`;
      }
      if (child !== undefined) {
        const name = sqlEscaped(child);
        return `
        INSERT INTO assistant_action (id, member_id, assistant, at, tool, summary, target, url)
        SELECT gen_random_uuid(), m.id, '${assistant}', ${at}, 'add_note', '${text}',
          'import:shot-' || c.id, 'https://family.example.com/children/' || c.id || '/medical'
        FROM member m, child c
        WHERE m.email = 'anna@example.com' AND c.name = '${name}' AND NOT c.deleted;`;
      }
      const name = sqlEscaped(list);
      return `
        INSERT INTO assistant_action (id, member_id, assistant, at, tool, summary, target, url)
        SELECT gen_random_uuid(), m.id, '${assistant}', ${at}, 'add_items', '${text}',
          'list:' || l.id, 'https://family.example.com/lists/' || l.id
        FROM member m, list l
        WHERE m.email = 'anna@example.com' AND l.name = '${name}' AND NOT l.deleted;`;
    });
    await sql(statements.join('\n'));
    await page.reload();
  };

/**
 * A step marking the catalog's Announcements as arrived straight in the database (only the
 * scheduler step records one), then reloading. `arrivals` are `{id, daysAgo}`: a catalog entry's id
 * and how many days before the run's now it arrived. Entries not named keep whatever the step
 * recorded. For an `isolate` route.
 */
export const announcementsArrived =
  (...arrivals) =>
  async (page, { sql }) => {
    const now = today().getTime();
    const statements = arrivals.map(({ id, daysAgo }) => {
      const at = `'${new Date(now - daysAgo * 24 * 60 * 60_000).toISOString()}'`;
      return `
        INSERT INTO announcement_sent (id, sent_at) VALUES ('${sqlEscaped(id)}', ${at})
        ON CONFLICT (id) DO UPDATE SET sent_at = EXCLUDED.sent_at;`;
    });
    await sql(statements.join('\n'));
    await page.reload();
  };

/** Init script: every sync pull answers without Lists, as if the Family had none yet. */
export const noLists = `
  const f = window.fetch;
  window.fetch = async (i, o) => {
    const r = await f(i, o);
    if (!String(i && i.url ? i.url : i).includes('/api/sync/pull')) return r;
    const body = await r.json();
    body.changes = body.changes.filter((c) => c.table !== 'list');
    return new Response(JSON.stringify(body), { status: r.status, headers: r.headers });
  };
`;

/** Init script: every sync pull answers with only the Children of these names (none: no Children). */
export const onlyChildren = (...names) => `
  const f = window.fetch;
  window.fetch = async (i, o) => {
    const r = await f(i, o);
    if (!String(i && i.url ? i.url : i).includes('/api/sync/pull')) return r;
    const body = await r.json();
    const names = ${JSON.stringify(names)};
    body.changes = body.changes.filter((c) => c.table !== 'child' || (c.fields && names.includes(c.fields.name)));
    return new Response(JSON.stringify(body), { status: r.status, headers: r.headers });
  };
`;

/** Init script: every sync pull answers without Child fields (the Child profile's empty state). */
export const noChildFields = `
  const f = window.fetch;
  window.fetch = async (i, o) => {
    const r = await f(i, o);
    if (!String(i && i.url ? i.url : i).includes('/api/sync/pull')) return r;
    const body = await r.json();
    body.changes = body.changes.filter((c) => c.table !== 'child_field' && c.table !== 'child_field_value');
    return new Response(JSON.stringify(body), { status: r.status, headers: r.headers });
  };
`;

/**
 * Init script: the server rejects every pushed operation with `code` (the rejection Toast). The
 * operations never reach the server (an empty push fetches the Version), so the server's value
 * comes back on the next pull, as after a real rejection.
 */
export const rejectPushes = (code) => `
  const f = window.fetch;
  window.fetch = async (i, o) => {
    if (!String(i && i.url ? i.url : i).includes('/api/sync/push')) return f(i, o);
    const ops = JSON.parse(o.body).operations;
    const r = await f(i, { ...o, body: JSON.stringify({ operations: [] }) });
    const body = await r.json();
    body.results = ops.map(() => ({ status: 'rejected', code: '${code}', params: {} }));
    return new Response(JSON.stringify(body), { status: r.status, headers: r.headers });
  };
`;

/** Init script: the clipboard refuses every write (the copy-failed fallback). */
export const failClipboard = `
  Object.defineProperty(Navigator.prototype, 'clipboard', { configurable: true, get() { return {
    write: () => Promise.reject(new DOMException('denied', 'NotAllowedError')),
    writeText: () => Promise.reject(new DOMException('denied', 'NotAllowedError')),
  }; } });
`;

/**
 * Init script: this device and push, for Settings «Уведомления». `permission` is `none` (no Push
 * API: Safari on iPhone, not installed), `default`, `denied` or `granted`; `subscribed` gives the
 * device a subscription (with keys the server accepts); `switchOn` makes the session, and every answer to
 * `/api/members/me` (her saves), say Анна's Notifications switch is on. Service workers are blocked in these runs, so `serviceWorker.ready`
 * is faked too.
 */
export const pushDevice = ({ permission, subscribed = false, switchOn = false }) => `
  ${
    permission === 'none'
      ? 'delete window.Notification; delete window.PushManager;'
      : `
  const json = {
    endpoint: 'https://push.example/screenshots',
    expirationTime: null,
    keys: {
      p256dh: 'BAECAwQFBgcICQoLDA0ODxAREhMUFRYXGBkaGxwdHh8gISIjJCUmJygpKissLS4vMDEyMzQ1Njc4OTo7PD0-P0A',
      auth: 'AAECAwQFBgcICQoLDA0ODw',
    },
  };
  const subscription = ${subscribed} ? { endpoint: json.endpoint, toJSON: () => json } : null;
  Object.defineProperty(window, 'Notification', { configurable: true, value: {
    permission: '${permission}',
    requestPermission: () => Promise.resolve('${permission}'),
  } });
  Object.defineProperty(navigator, 'serviceWorker', { configurable: true, value: {
    ready: Promise.resolve({ pushManager: {
      getSubscription: () => Promise.resolve(subscription),
      subscribe: () => Promise.reject(new DOMException('', 'NotAllowedError')),
    } }),
    register: () => new Promise(() => {}),
    getRegistration: () => Promise.resolve(undefined),
    controller: null,
    addEventListener: () => {},
    removeEventListener: () => {},
  } });`
  }
  ${
    switchOn
      ? `
  const f = window.fetch;
  window.fetch = async (i, o) => {
    const r = await f(i, o);
    const url = String(i && i.url ? i.url : i);
    const isMe = url.includes('/api/members/me');
    if (!url.includes('/api/auth/session') && !isMe) return r;
    const body = await r.json();
    if (body.member) body.member.notificationsEnabled = true;
    if (isMe) body.notificationsEnabled = true;
    return new Response(JSON.stringify(body), { status: r.status, headers: r.headers });
  };`
      : ''
  }
`;

/**
 * Init script: an installed app whose check for an update finds a new version that keeps
 * installing and never takes over (service workers are blocked in these runs).
 */
export const updateInstalling = `
  const registration = { installing: {}, waiting: null, update: () => Promise.resolve() };
  Object.defineProperty(navigator, 'serviceWorker', { configurable: true, value: {
    ready: new Promise(() => {}),
    register: () => new Promise(() => {}),
    getRegistration: () => Promise.resolve(registration),
    controller: {},
    addEventListener: () => {},
    removeEventListener: () => {},
  } });
`;

/**
 * Init script: the page is under a service worker, so videos can be saved on the device (service
 * workers are blocked in these runs; `playsFromDevice` in screens.mjs answers in its place).
 */
export const underWorker = `
  Object.defineProperty(navigator, 'serviceWorker', { configurable: true, value: {
    ready: new Promise(() => {}),
    register: () => new Promise(() => {}),
    getRegistration: () => Promise.resolve(undefined),
    controller: {},
    addEventListener: () => {},
    removeEventListener: () => {},
  } });
`;

/** Init script: a timer of `ms` ends after a second (a state that comes only after a long wait);
 * `ms` is the app's own constant, so a route that uses it follows a change there. */
export const shortenTimer = (ms) =>
  `const t = window.setTimeout; window.setTimeout = (f, d, ...a) => t(f, d === ${ms} ? 1000 : d, ...a);`;

/** Init script: PUTs whose path starts with `prefix` wait `ms` before going out (a slow save). */
export const slowPut = (prefix, ms) => async (page) => {
  await page.route(
    (url) => url.pathname.startsWith(prefix),
    async (route) => {
      if (route.request().method() === 'PUT') await new Promise((r) => setTimeout(r, ms));
      await route.continue().catch(() => {});
    },
  );
};

/** A Settings section, found by its header (sections are `region`s named by it). */
export const section = (name) => `role=region[name="${name}"]`;

/** Scrolls a Settings section into view, then `by` pixels further. */
export const toSection =
  (name, by = 0) =>
  async (page) => {
    const s = page.locator(section(name));
    await s.waitFor();
    await s.scrollIntoViewIfNeeded();
    if (by) await page.evaluate((y) => window.scrollBy(0, y), by);
  };

/** Turns on edit mode in a Settings section. */
export const editIn = (name) => ({ click: `${section(name)} >> role=button[name="Изменить"]` });

/**
 * The row actions of the first row in a section (or its first row with `rowText`). Touch: a real swipe left through CDP (Playwright
 * has no swipe). Mouse: a right-click, which opens the row's context menu.
 */
export const rowActions = (sectionName, rowText) => async (page, ctx) => {
  const rows = page.locator(`${section(sectionName)} >> role=listitem`);
  const row = (rowText === undefined ? rows : rows.filter({ hasText: rowText })).first();
  await row.waitFor();
  await toSection(sectionName, 120)(page);
  const box = await row.boundingBox();
  if (!ctx.hasTouch) {
    await row.click({ button: 'right', position: { x: Math.min(200, box.width / 2), y: box.height / 2 } });
    await page.waitForTimeout(400);
    return;
  }
  const y = box.y + box.height / 2;
  await (await drag(page, { x: box.x + 300, y }, [-260, 0])).lift();
  await page.waitForTimeout(400);
};

/**
 * Opens the menu of the List row (a link) named `name` as a person does. Touch: a finger held on it
 * for longer than half a second through CDP (Playwright has no long press), then lifted. Mouse: a
 * right-click.
 */
export const rowMenu = (name, scope = 'role=main') => async (page, ctx) => {
  const row = page.locator(`${scope} >> role=link[name=/${name}/]`).first();
  await row.waitFor();
  await row.scrollIntoViewIfNeeded();
  const box = await row.boundingBox();
  const at = { x: Math.min(120, box.width / 2), y: box.height / 2 };
  if (!ctx.hasTouch) {
    await row.click({ button: 'right', position: at });
  } else {
    const finger = await drag(page, { x: box.x + at.x, y: box.y + at.y }, [0, 0]);
    await page.waitForTimeout(700);
    await finger.lift();
  }
  await page.locator('role=menu').waitFor();
};

/** Where a finger goes down on `selector`: 100px (or `x`) from the left edge, in its middle. */
async function startOn(page, selector, x = 100) {
  const target = page.locator(selector).first();
  await target.waitFor();
  const box = await target.boundingBox();
  return { x, y: box.y + box.height / 2 };
}

/**
 * A real finger through CDP (Playwright has no swipe) put down and moved by `[dx, dy]`, at most 10px
 * at a time; it stays on the screen until `lift`.
 */
async function drag(page, { x, y }, [dx, dy]) {
  const cdp = await page.context().newCDPSession(page);
  const send = (type, ...touchPoints) => cdp.send('Input.dispatchTouchEvent', { type, touchPoints });
  await send('touchStart', { x, y });
  const count = Math.ceil(Math.max(Math.abs(dx), Math.abs(dy)) / 10);
  for (let i = 1; i <= count; i++) {
    await send('touchMove', { x: x + (dx * i) / count, y: y + (dy * i) / count });
    await page.waitForTimeout(16);
  }
  return { lift: () => send('touchEnd') };
}

/**
 * A finger on `selector` swiping back by `by` px and still on the screen: the circle at the left
 * edge must be `wanted`, `ready` (`accent`: letting go goes back) or `waiting` (grey). Mouse: nothing,
 * there is no such gesture.
 */
export const holdSwipeBack = (selector, by, wanted) => async (page, ctx) => {
  if (!ctx.hasTouch) return;
  await drag(page, await startOn(page, selector), [by, 0]);
  // Longer than a quick flick, after which only the distance counts.
  await page.waitForTimeout(500);
  const state = await page.locator('[data-swipe-back]').getAttribute('data-swipe-back', { timeout: 2000 });
  if (state !== wanted) throw new Error(`swiped back by ${by}px: the circle is ${state}, not ${wanted}`);
};

/**
 * A finger moved from the point `start` by `by` and lifted, which must neither show the circle of a swipe
 * back nor leave the screen; `doing` names it in the error.
 */
async function dragWithoutGoingBack(page, start, by, doing) {
  const address = page.url();
  const finger = await drag(page, start, by);
  if (await page.locator('[data-swipe-back]').count()) throw new Error(`${doing} shows the circle of a swipe back`);
  await finger.lift();
  await page.waitForTimeout(600);
  if (page.url() !== address) throw new Error(`${doing} left the screen for ${page.url()}`);
}

/**
 * Checks that a finger going up from `selector`, a little sideways too, scrolls the page and doesn't
 * go back. Mouse: nothing.
 */
export const scrollWithFinger = (selector) => async (page, ctx) => {
  if (!ctx.hasTouch) return;
  await dragWithoutGoingBack(page, await startOn(page, selector), [100, -250], 'scrolling');
  const scrolled = await page.evaluate(() => window.scrollY);
  if (scrolled < 100) throw new Error(`the finger scrolled the page by ${scrolled}px only`);
};

/**
 * Swipes the first row of a section open, then checks that a swipe right only closes it: one from
 * `selector`, then, with the row open again, one from «Удалить» itself. Mouse: nothing.
 */
export const closeRowWithFinger = (sectionName, selector) => async (page, ctx) => {
  if (!ctx.hasTouch) return;
  const revealed = page.locator('role=button[name="Удалить"]');
  const onDelete = async () => {
    const box = await revealed.boundingBox();
    return { x: box.x + 10, y: box.y + box.height / 2 };
  };
  for (const start of [() => startOn(page, selector), onDelete]) {
    await rowActions(sectionName)(page, ctx);
    await revealed.waitFor();
    await dragWithoutGoingBack(page, await start(), [70, 0], 'closing a row');
    await revealed.waitFor({ state: 'detached', timeout: 2000 });
  }
  if (await page.locator('role=dialog').count()) throw new Error('a swipe from «Удалить» asks to delete');
};

/**
 * A swipe left from `selector`, lifted, on a screen with tabs: the tab labelled `label` must be chosen,
 * with no circle on the way and the same screen still open. Mouse: a click on the tab.
 */
export const swipeToTab = (label, selector) => async (page, ctx) => {
  if (ctx.hasTouch) {
    await dragWithoutGoingBack(page, await startOn(page, selector, 300), [-150, 0], 'changing the tab');
  } else {
    await page.locator(`role=main >> label:has-text("${label}")`).click();
  }
  await page.locator(`role=radio[name="${label}"][checked=true]`).waitFor({ timeout: 2000 });
};

/**
 * Holds a finger that went `by` px left from `selector` towards the tab `label`, which must light up:
 * letting go turns to it. Mouse: nothing.
 */
export const holdTabSwipe = (label, selector, by) => async (page, ctx) => {
  if (!ctx.hasTouch) return;
  // The shots have reduced motion, with which nothing slides.
  await page.emulateMedia({ reducedMotion: 'no-preference' });
  await drag(page, await startOn(page, selector, 300), [-by, 0]);
  await page.locator(`role=main >> label:has-text("${label}") >> [data-turning-to]`).waitFor({ state: 'attached', timeout: 2000 });
};

/** Switches «Отладка свайпов» on, as its switch in Settings does, and opens the screen again. */
export const showSwipeDebug = async (page) => {
  await page.evaluate(() => localStorage.setItem('family-app.swipe-debug', 'on'));
  await page.reload();
};

/** A swipe back from `selector`, lifted: the screen titled `title` must open. Mouse: its back link. */
export const swipeBackTo = (title, selector) => async (page, ctx) => {
  if (ctx.hasTouch) await (await drag(page, await startOn(page, selector), [150, 0])).lift();
  else await page.locator('role=banner >> role=link').first().click();
  await page.locator(`role=heading[level=1][name="${title}"]`).waitFor({ timeout: 5000 });
};
