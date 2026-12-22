// The scenarios of scripts/update-flow-test.sh, on the builds in <builds>/old and <builds>/new. Each
// installs the old version in its own browser context and on its own server, changes what the server
// has, and opens an address the old version doesn't know.
import fs from 'node:fs';
import http from 'node:http';
import { createRequire } from 'node:module';
import path from 'node:path';
import { NEW_SCREEN } from './newScreen.mjs';

const { chromium } = createRequire(new URL('../screenshot/package.json', import.meta.url))(
  'playwright',
);
const [builds] = process.argv.slice(2);
const texts = JSON.parse(
  fs.readFileSync(new URL('../../web/src/shared/i18n/locales/ru.json', import.meta.url), 'utf8'),
).unknownAddress;

const TYPES = {
  '.js': 'text/javascript',
  '.css': 'text/css',
  '.html': 'text/html',
  '.svg': 'image/svg+xml',
  '.png': 'image/png',
  '.ico': 'image/x-icon',
  '.webmanifest': 'application/manifest+json',
};
const SESSION = {
  bootstrapRequired: false,
  member: {
    id: '00000000-0000-4000-8000-000000000001',
    email: 'anna@example.com',
    displayName: 'Анна',
    grammaticalGender: 'FEMININE',
    notificationsEnabled: false,
  },
};

/** A server of the web app: `version` is the build it has, `stalled` leaves its files unanswered. */
async function startServer() {
  const state = { version: 'old', stalled: false };
  const server = http.createServer((request, response) => {
    const { pathname } = new URL(request.url, 'http://localhost');
    if (pathname === '/api/auth/session') {
      response.setHeader('content-type', 'application/json');
      response.end(JSON.stringify(SESSION));
      return;
    }
    if (pathname.startsWith('/api')) {
      response.writeHead(503).end();
      return;
    }
    if (pathname.startsWith('/assets/') && state.stalled) return;
    let file = path.join(builds, state.version, pathname);
    if (!fs.existsSync(file) || fs.statSync(file).isDirectory()) {
      if (pathname.startsWith('/assets/')) {
        response.writeHead(404).end();
        return;
      }
      file = path.join(builds, state.version, 'index.html');
    }
    response.setHeader('content-type', TYPES[path.extname(file)] ?? 'application/octet-stream');
    response.setHeader('cache-control', 'no-cache');
    fs.createReadStream(file).pipe(response);
  });
  await new Promise((resolve) => server.listen(0, '127.0.0.1', resolve));
  return {
    state,
    url: `http://localhost:${server.address().port}`,
    close: () => {
      server.closeAllConnections();
      server.close();
    },
  };
}

/**
 * The new worker takes over while the page is loading, before main.tsx listens for it: the page's
 * main thread is busy while another tab installs the new version, and the event is lost.
 */
async function takeOverDuringLoad({ context, page, url }) {
  const other = await context.newPage();
  await other.goto(`${url}/manifest.webmanifest`);
  await page.addInitScript(() => {
    if (sessionStorage.getItem('update-flow.raced')) return;
    sessionStorage.setItem('update-flow.raced', '1');
    navigator.serviceWorker.addEventListener('controllerchange', (event) => {
      event.stopImmediatePropagation();
    });
    const end = Date.now() + 4000;
    while (Date.now() < end);
  });
  setTimeout(() => {
    void other.evaluate(async () => {
      const registration = await navigator.serviceWorker.getRegistration('/');
      await registration.update();
    });
  }, 500);
}

const UNKNOWN = '/no-such-screen';
const newVersion = ({ state }) => {
  state.version = 'new';
};

/** `shows`: the text it ends on; `loads`: how often the page loads, 2 when it reloads once. */
const SCENARIOS = [
  {
    name: 'the new version has the screen: one reload, query and hash kept',
    change: newVersion,
    address: `${NEW_SCREEN.path}?tab=2#end`,
    shows: NEW_SCREEN.text,
    loads: 2,
  },
  {
    name: 'the new version lacks the screen too: one reload, no loop',
    change: newVersion,
    address: UNKNOWN,
    shows: texts.notFound,
    loads: 2,
  },
  {
    name: 'no new version',
    change: () => {},
    address: UNKNOWN,
    shows: texts.notFound,
    loads: 1,
  },
  {
    name: 'offline',
    change: ({ context }) => context.setOffline(true),
    address: UNKNOWN,
    shows: texts.notFound,
    loads: 1,
  },
  {
    name: 'the install never finishes',
    change: ({ state }) => {
      state.version = 'new';
      state.stalled = true;
    },
    address: NEW_SCREEN.path,
    shows: texts.late,
    loads: 1,
  },
  {
    name: 'the worker is replaced while the page loads: one reload',
    change: async (app) => {
      newVersion(app);
      await takeOverDuringLoad(app);
    },
    address: NEW_SCREEN.path,
    shows: NEW_SCREEN.text,
    loads: 2,
  },
];

/** Runs a scenario; returns what went wrong, or an empty list. */
async function run(browser, { change, address, shows, loads: expectedLoads }) {
  const { state, url, close } = await startServer();
  const context = await browser.newContext();
  try {
    const page = await context.newPage();
    await page.goto(url);
    await page.waitForFunction(() => navigator.serviceWorker.controller !== null);
    await change({ state, context, page, url });

    let loads = 0;
    page.on('domcontentloaded', () => loads++);
    await page.goto(url + address);
    const text = page.getByText(shows);
    // Longer than takeUpdate waits for a new version (UPDATE_WAIT_MS, 15 s).
    await text.waitFor({ timeout: 25_000 }).catch(() => {});
    // Time for a reload too many.
    await page.waitForTimeout(3000);

    const problems = [];
    if (!(await text.isVisible())) {
      const seen = (await page.locator('body').innerText()).trim().replaceAll('\n', ' · ');
      problems.push(`doesn't show «${shows}» but «${seen}»`);
    }
    if (loads !== expectedLoads) problems.push(`loaded ${loads} times, not ${expectedLoads}`);
    if (page.url() !== url + address) problems.push(`is at ${page.url().slice(url.length)}`);
    return problems;
  } finally {
    await context.close();
    close();
  }
}

for (const name of ['notFound', 'late']) {
  if (!texts[name]) throw new Error(`ru.json has no text unknownAddress.${name}`);
}
const browser = await chromium.launch({ channel: 'chrome' });
let failures = 0;
await Promise.all(
  SCENARIOS.map(async (scenario) => {
    const problems = await run(browser, scenario).catch((error) => [String(error)]);
    if (problems.length > 0) failures++;
    console.log(`${problems.length > 0 ? 'FAIL' : 'ok  '} ${scenario.name}`);
    for (const problem of problems) console.log(`       ${problem}`);
  }),
);
await browser.close();
if (failures > 0) {
  console.error(`update-flow-test: ${failures} scenario(s) failed`);
  process.exit(1);
}
console.log('update-flow-test: all scenarios passed');
