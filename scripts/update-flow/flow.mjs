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

/** The request that makes the other tab take the new version (`takeOverDuringLoad`). */
const TAKE_OVER_PATH = '/api/update-flow/take-over';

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

/**
 * A server of the web app: `version` is the build it has, `stalled` leaves its files unanswered,
 * `unreachable` drops every connection (Playwright's `setOffline` doesn't reach the service worker),
 * `takeOver` runs on a request to TAKE_OVER_PATH before its answer.
 */
async function startServer() {
  const state = {
    version: 'old',
    stalled: false,
    unreachable: false,
    takeOver: undefined,
  };
  const server = http.createServer((request, response) => {
    if (state.unreachable) {
      request.socket.destroy();
      return;
    }
    const { pathname } = new URL(request.url, 'http://localhost');
    if (pathname === '/api/auth/session') {
      response.setHeader('content-type', 'application/json');
      response.end(JSON.stringify(SESSION));
      return;
    }
    if (pathname === TAKE_OVER_PATH) {
      state.takeOver().then(
        () => response.end(),
        () => response.writeHead(500).end(),
      );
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
 * The new worker takes over while the page is loading, just before the app listens for it: there the
 * page waits, in a synchronous request, until another tab has seen the new worker take over, and the
 * event is lost.
 */
async function takeOverDuringLoad({ state, context, page, url }) {
  const other = await context.newPage();
  await other.goto(`${url}/manifest.webmanifest`);
  state.takeOver = () =>
    other.evaluate(async () => {
      const takenOver = new Promise((resolve) => {
        navigator.serviceWorker.addEventListener('controllerchange', resolve, {
          once: true,
        });
      });
      const registration = await navigator.serviceWorker.getRegistration('/');
      await registration.update();
      await takenOver;
    });
  await page.addInitScript((takeOverPath) => {
    if (sessionStorage.getItem('update-flow.taken-over')) return;
    const workers = navigator.serviceWorker;
    const listen = workers.addEventListener.bind(workers);
    workers.addEventListener = (type, ...rest) => {
      if (type === 'controllerchange' && !sessionStorage.getItem('update-flow.taken-over')) {
        sessionStorage.setItem('update-flow.taken-over', '1');
        listen(type, (event) => event.stopImmediatePropagation());
        const request = new XMLHttpRequest();
        request.open('POST', takeOverPath, false);
        request.send();
      }
      listen(type, ...rest);
    };
  }, TAKE_OVER_PATH);
}

/**
 * Reports each screen the page shows to `window.sawScreen`, by its structure: the texts may change
 * without the flow changing.
 */
function watchScreens(newScreenText) {
  let last;
  const look = () => {
    const alert = document.querySelector('main [role="alert"]')?.closest('main');
    let screen;
    if (document.body?.innerText.trim() === newScreenText) screen = 'new screen';
    else if (alert?.querySelector('a[href="/"]')) screen = 'no such page';
    else if (alert?.querySelector('button')) screen = 'not updated';
    if (screen !== undefined && screen !== last) void window.sawScreen(screen);
    last = screen;
  };
  new MutationObserver(look).observe(document, {
    childList: true,
    subtree: true,
  });
}

const UNKNOWN = '/no-such-screen';
const newVersion = ({ state }) => {
  state.version = 'new';
};

/**
 * `shows`: the only screen it shows besides «Обновляем приложение…»; `loads`: how often the page
 * loads, 2 when it reloads once.
 */
const SCENARIOS = [
  {
    name: 'the new version has the screen: one reload, query and hash kept',
    change: newVersion,
    address: `${NEW_SCREEN.path}?tab=2#end`,
    shows: 'new screen',
    loads: 2,
  },
  {
    name: 'the new version lacks the screen too: one reload, no loop',
    change: newVersion,
    address: UNKNOWN,
    shows: 'no such page',
    loads: 2,
  },
  {
    name: 'no new version',
    change: () => {},
    address: UNKNOWN,
    shows: 'no such page',
    loads: 1,
  },
  {
    name: 'offline, though there is a new version',
    change: ({ state }) => {
      state.version = 'new';
      state.unreachable = true;
    },
    address: NEW_SCREEN.path,
    shows: 'no such page',
    loads: 1,
  },
  {
    name: 'the install never finishes',
    change: ({ state }) => {
      state.version = 'new';
      state.stalled = true;
    },
    address: NEW_SCREEN.path,
    shows: 'not updated',
    loads: 1,
  },
  {
    name: 'the worker is replaced while the page loads: one reload',
    change: async (app) => {
      newVersion(app);
      await takeOverDuringLoad(app);
    },
    address: NEW_SCREEN.path,
    shows: 'new screen',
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
    const screens = [];
    let sawExpected;
    const expected = new Promise((resolve) => {
      sawExpected = resolve;
    });
    await page.exposeFunction('sawScreen', (screen) => {
      screens.push(screen);
      if (screen === shows) sawExpected();
    });
    await page.addInitScript(watchScreens, NEW_SCREEN.text);
    await page.goto(url + address);
    // Longer than takeUpdate waits for a new version (UPDATE_WAIT_MS, 15 s).
    await Promise.race([expected, page.waitForTimeout(25_000)]);
    // Time for a reload too many.
    await page.waitForTimeout(3000);

    const problems = [];
    if (screens.join() !== shows) {
      problems.push(`shows ${screens.join(', then ') || 'no screen'}, not just ${shows}`);
    }
    if (loads !== expectedLoads) problems.push(`loaded ${loads} times, not ${expectedLoads}`);
    if (page.url() !== url + address) problems.push(`is at ${page.url().slice(url.length)}`);
    return problems;
  } finally {
    await context.close();
    close();
  }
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
