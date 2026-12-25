#!/usr/bin/env node
// Screenshots of the web app at 390px touch and 1280px mouse, in light and dark. Run it through
// scripts/screenshot.sh; README.md next to this file has the options and the screens file format.
// Not part of CI.
//
// Starts, from the given worktree: a throwaway PostgreSQL 18 container (docker, random host port,
// tmpfs), the backend jar (`./gradlew bootJar`, then `java -jar` on a free port), and the Vite dev
// server (free port, BACKEND_URL pointing at that backend). Seeds data through the real API, shoots
// every route in 4 variants (390x844 touch / 1280x800 mouse x light / dark), tears everything down.
// `--date` (or a route's `date`) shifts the backend's clock and the browser's to that day at 10:00
// Europe/Berlin; `--gallery` writes <out>/index.html with every shot. Each shot also gets a preview
// at half its pixel size in <out>/previews/, the one an agent reads (a quarter of the pixels), and
// <out>/sheets/ has the previews of each variant side by side (sheets.mjs).
import { spawn, execFile } from 'node:child_process';
import { promisify } from 'node:util';
import fs from 'node:fs';
import path from 'node:path';
import net from 'node:net';
import { fileURLToPath, pathToFileURL } from 'node:url';
import { chromium } from 'playwright';
import { checkDate, localDate, localDateTime, runsByDate, setShotDate, shotClockIsDated, shotNow, ZONE } from './dates.mjs';
import { changedRoutes } from './changed.mjs';
import { publishedPort } from './docker.mjs';
import { writeGallery } from './gallery.mjs';
import { planSheets, sheetHtml, sheetPath } from './sheets.mjs';
import { collectLayout, layoutProblems } from './layout.mjs';

const HERE = path.dirname(fileURLToPath(import.meta.url));

const exec = promisify(execFile);

// ---------- arguments --------------------------------------------------------------------------
function parseArgs(argv) {
  const a = {
    worktree: path.resolve(HERE, '../..'),
    config: path.join(HERE, 'screens.mjs'),
    variants: null,
    only: null,
    changed: false,
    skipBuild: false,
    date: null,
    gallery: false,
  };
  for (let i = 0; i < argv.length; i++) {
    const k = argv[i];
    const v = () => argv[++i];
    if (k === '--worktree') a.worktree = v();
    else if (k === '--config') a.config = v();
    else if (k === '--out') a.out = v();
    else if (k === '--variants') a.variants = v().split(',');
    else if (k === '--only') a.only = v().split(',');
    else if (k === '--changed') a.changed = true;
    else if (k === '--skip-build') a.skipBuild = true;
    else if (k === '--date') a.date = checkDate(v(), '--date');
    else if (k === '--gallery') a.gallery = true;
    else if (k === '-h' || k === '--help') a.help = true;
    else throw new Error(`unknown argument ${k}`);
  }
  return a;
}
const args = parseArgs(process.argv.slice(2));
if (args.help || !args.out) {
  console.error(
    'usage: scripts/screenshot.sh --out <dir> [--changed] [--only name,...] [--config <screens.mjs|.json>] ' +
      '[--worktree <path>] [--variants mobile-light,mobile-dark,desktop-light,desktop-dark] [--skip-build] ' +
      '[--date YYYY-MM-DD] [--gallery]',
  );
  process.exit(2);
}
const worktree = path.resolve(args.worktree);
const outDir = path.resolve(args.out);
const logDir = path.join(outDir, '_logs');
fs.mkdirSync(logDir, { recursive: true });

const VARIANTS = {
  'mobile-light': { viewport: { width: 390, height: 844 }, hasTouch: true, isMobile: true, deviceScaleFactor: 2, colorScheme: 'light' },
  'mobile-dark': { viewport: { width: 390, height: 844 }, hasTouch: true, isMobile: true, deviceScaleFactor: 2, colorScheme: 'dark' },
  'desktop-light': { viewport: { width: 1280, height: 800 }, hasTouch: false, isMobile: false, deviceScaleFactor: 1, colorScheme: 'light' },
  'desktop-dark': { viewport: { width: 1280, height: 800 }, hasTouch: false, isMobile: false, deviceScaleFactor: 1, colorScheme: 'dark' },
};
const variantNames = args.variants ?? Object.keys(VARIANTS);
for (const v of variantNames) if (!VARIANTS[v]) throw new Error(`unknown variant ${v}`);

// ---------- config -----------------------------------------------------------------------------
async function loadConfig(file) {
  const abs = path.resolve(file);
  if (abs.endsWith('.json')) return JSON.parse(fs.readFileSync(abs, 'utf8'));
  return (await import(pathToFileURL(abs).href)).default;
}
/** The routes of this checkout's screens.mjs that differ from the merge base with origin/main. */
async function changedNames() {
  if (path.resolve(args.config) !== path.join(HERE, 'screens.mjs')) throw new Error('--changed reads screens.mjs only');
  const files = ['screens.mjs', 'helpers.mjs', 'dates.mjs'];
  const git = async (...a) => (await exec('git', ['-C', HERE, ...a], { maxBuffer: 1 << 26 })).stdout;
  const base = (await git('merge-base', 'origin/main', 'HEAD')).trim();
  const before = await Promise.all(files.map((f) => git('show', `${base}:./${f}`)));
  const after = files.map((f) => fs.readFileSync(path.join(HERE, f), 'utf8'));
  return changedRoutes(before, after, routes.map((r) => r.name));
}
// The screens file loads on the `--date` clock, so what it works out at load (a year) matches it.
setShotDate(args.date);
const config = await loadConfig(args.config);
let routes = config.routes ?? [];
if (args.only || args.changed) {
  const wanted = new Set([...(args.only ?? []), ...(args.changed ? await changedNames() : [])]);
  if (args.changed && !wanted.size) {
    console.log('--changed: no route differs from origin/main');
    process.exit(0);
  }
  routes = routes.filter((r) => wanted.has(r.name));
  if (args.changed) console.log(`--changed: ${routes.map((r) => r.name).join(',')}`);
}
if (!routes.length) throw new Error('no routes to shoot');
for (const r of routes) if (r.date !== undefined) checkDate(r.date, `route ${r.name}: date`);

// ---------- process management -----------------------------------------------------------------
const cleanups = [];
let cleaning = false;
async function cleanup() {
  if (cleaning) return;
  cleaning = true;
  for (const fn of cleanups.reverse()) {
    try {
      await fn();
    } catch (e) {
      console.error('cleanup:', e.message);
    }
  }
}
for (const sig of ['SIGINT', 'SIGTERM', 'SIGHUP']) {
  process.on(sig, async () => {
    console.error(`\n${sig}: tearing down`);
    await cleanup();
    process.exit(130);
  });
}

const log = (...m) => console.log(`[shoot ${new Date().toISOString().slice(11, 19)}]`, ...m);

function freePort() {
  return new Promise((resolve, reject) => {
    const s = net.createServer();
    s.unref();
    s.on('error', reject);
    s.listen(0, '127.0.0.1', () => {
      const { port } = s.address();
      s.close(() => resolve(port));
    });
  });
}

/** Spawns a long-running process in its own process group, logging to _logs/<name>.log. */
function startProcess(name, cmd, cmdArgs, opts) {
  const out = fs.openSync(path.join(logDir, `${name}.log`), 'w');
  const child = spawn(cmd, cmdArgs, { ...opts, detached: true, stdio: ['ignore', out, out] });
  let exited = false;
  child.on('exit', () => (exited = true));
  const stop = async () => {
    if (exited) return;
    try {
      process.kill(-child.pid, 'SIGTERM');
    } catch {}
    for (let i = 0; i < 50 && !exited; i++) await sleep(100);
    if (!exited)
      try {
        process.kill(-child.pid, 'SIGKILL');
      } catch {}
  };
  cleanups.push(stop);
  return { child, stop, isExited: () => exited };
}
const sleep = (ms) => new Promise((r) => setTimeout(r, ms));

async function waitFor(what, fn, { timeoutMs = 180_000, proc } = {}) {
  const start = Date.now();
  while (Date.now() - start < timeoutMs) {
    if (proc?.isExited()) throw new Error(`${what}: process exited early, see ${logDir}`);
    try {
      if (await fn()) return;
    } catch {}
    await sleep(500);
  }
  throw new Error(`${what}: timed out, see ${logDir}`);
}

/** Node 22+, as scripts/check.sh finds it (PATH, else Homebrew's keg-only node@22). */
function nodeEnvPath() {
  const major = Number(process.versions.node.split('.')[0]);
  if (major >= 22) return process.env.PATH;
  for (const d of ['/opt/homebrew/opt/node@22/bin', '/usr/local/opt/node@22/bin'])
    if (fs.existsSync(`${d}/node`)) return `${d}:${process.env.PATH}`;
  throw new Error('Node 22+ not found');
}

// ---------- services ---------------------------------------------------------------------------
const runId = `${process.pid}-${Date.now().toString(36)}`;
const DB = { name: 'family', user: 'family', password: 'family' };

async function startPostgres() {
  const name = `family-shot-${runId}`;
  log(`postgres: starting container ${name}`);
  await exec('docker', [
    'run', '-d', '--rm', '--name', name,
    '-e', `POSTGRES_DB=${DB.name}`, '-e', `POSTGRES_USER=${DB.user}`, '-e', `POSTGRES_PASSWORD=${DB.password}`,
    '--tmpfs', '/var/lib/postgresql', '-p', '127.0.0.1::5432', 'postgres:18',
  ]);
  cleanups.push(async () => {
    log(`postgres: removing ${name}`);
    await exec('docker', ['rm', '-f', name]).catch(() => {});
  });
  const port = await publishedPort(async () => (await exec('docker', ['port', name, '5432/tcp'])).stdout);
  // pg_isready answers early during initdb's temporary server; require a real query over TCP.
  await waitFor('postgres', async () => {
    await exec('docker', ['exec', name, 'psql', '-h', '127.0.0.1', '-U', DB.user, '-d', DB.name, '-tAc', 'SELECT 1']);
    return true;
  }, { timeoutMs: 60_000 });
  log(`postgres: ready on 127.0.0.1:${port}`);
  return { name, port };
}

async function buildBackend() {
  const dir = path.join(worktree, 'backend');
  const libs = path.join(dir, 'build', 'libs');
  if (!args.skipBuild) {
    log('backend: ./gradlew bootJar (log: _logs/gradle.log)');
    const out = fs.openSync(path.join(logDir, 'gradle.log'), 'w');
    const code = await new Promise((resolve) => {
      const p = spawn('./gradlew', ['bootJar', '--console=plain'], { cwd: dir, stdio: ['ignore', out, out] });
      p.on('exit', resolve);
    });
    if (code !== 0) throw new Error(`gradle bootJar failed (exit ${code}), see ${logDir}/gradle.log`);
  }
  const jar = fs.readdirSync(libs).find((f) => f.endsWith('.jar') && !f.endsWith('-plain.jar'));
  if (!jar) throw new Error(`no boot jar in ${libs}`);
  return path.join(libs, jar);
}

// The local-only keys the app requires (VAPID, Document encryption), as KEY=VALUE lines.
function devSecrets() {
  const file = path.join(path.dirname(fileURLToPath(import.meta.url)), '..', 'lib', 'dev-secrets.env');
  return Object.fromEntries(
    fs
      .readFileSync(file, 'utf8')
      .split('\n')
      .filter((line) => /^[A-Z_]+=/.test(line))
      .map((line) => [line.slice(0, line.indexOf('=')), line.slice(line.indexOf('=') + 1)]),
  );
}

function backendEnv(pg, port) {
  // A dated run: the Clock bean starts at the run's now (TimeConfig, backend.md "Configuration").
  // Without a date, neither is passed on, even if this shell has them.
  const { SPRING_PROFILES_ACTIVE, SCREENSHOT_CLOCK_START, ...env } = process.env;
  const clock = shotClockIsDated()
    ? { SPRING_PROFILES_ACTIVE: 'screenshot', SCREENSHOT_CLOCK_START: localDateTime(shotNow()) }
    : {};
  return {
    ...env,
    ...clock,
    // The installation's zone is the browser's, so both count today alike.
    TZ: ZONE,
    ...devSecrets(),
    DATASOURCE_URL: `jdbc:postgresql://127.0.0.1:${pg.port}/${DB.name}`,
    DATASOURCE_USERNAME: DB.user,
    DATASOURCE_PASSWORD: DB.password,
    SERVER_PORT: String(port),
    DOMAIN: 'localhost',
    // The seed registers four OAuth clients from one address, again for every variant of an
    // `isolate` route: far more than an Assistant's per-IP limit allows in an hour.
    ASSISTANTS_REGISTRATION_LIMIT_PER_IP: '100000',
    // A Link saved by a step has a made-up address: no real site is asked for its page (#263).
    LINKS_PREVIEWS_ENABLED: 'false',
    // Document files of this run, next to its logs (the folder store, as `scripts/dev.sh` uses).
    DOCUMENTS_FOLDER: path.join(logDir, 'documents'),
    VIDEOS_FOLDER: path.join(logDir, 'videos'),
  };
}

function javaBin() {
  return process.env.JAVA_HOME ? path.join(process.env.JAVA_HOME, 'bin', 'java') : 'java';
}

let backendStarts = 0;
/** Starts the backend on `port` (a free one if not given): again on the same one after a restart. */
async function startBackend(jar, pg, port) {
  port ??= await freePort();
  backendStarts += 1;
  const date = shotClockIsDated() ? `, clock at ${localDateTime(shotNow())} ${ZONE}` : '';
  log(`backend: java -jar ${path.relative(worktree, jar)} on :${port}${date}`);
  const proc = startProcess(backendStarts === 1 ? 'backend' : `backend-${backendStarts}`, javaBin(), ['-jar', jar], { env: backendEnv(pg, port) });
  await waitFor('backend', async () => (await fetch(`http://127.0.0.1:${port}/actuator/health`)).ok, { proc });
  log('backend: healthy');
  return { port, proc };
}

async function startVite(backendPort) {
  const web = path.join(worktree, 'web');
  const PATH = nodeEnvPath();
  const lock = path.join(web, 'node_modules', '.package-lock.json');
  if (!fs.existsSync(lock) || fs.statSync(path.join(web, 'package-lock.json')).mtimeMs > fs.statSync(lock).mtimeMs) {
    log('web: npm ci (log: _logs/npm.log)');
    const out = fs.openSync(path.join(logDir, 'npm.log'), 'w');
    const code = await new Promise((resolve) => {
      const p = spawn('npm', ['ci'], { cwd: web, env: { ...process.env, PATH }, stdio: ['ignore', out, out] });
      p.on('exit', resolve);
    });
    if (code !== 0) throw new Error(`npm ci failed, see ${logDir}/npm.log`);
  }
  const port = await freePort();
  log(`web: vite on :${port}`);
  const proc = startProcess('vite', 'node', ['node_modules/vite/bin/vite.js', '--port', String(port), '--strictPort', '--host', '127.0.0.1'], {
    cwd: web,
    env: { ...process.env, PATH, BACKEND_URL: `http://127.0.0.1:${backendPort}` },
  });
  await waitFor('vite', async () => (await fetch(`http://127.0.0.1:${port}/`)).ok, { proc, timeoutMs: 60_000 });
  log('web: vite ready');
  // `localhost` (not 127.0.0.1) so Secure cookies and crypto.randomUUID() work like in dev.
  return { url: `http://localhost:${port}`, proc };
}

/** Runs the operator command `reset-password <email>` and returns the token from the printed link. */
async function createResetToken(jar, pg, email) {
  const { stdout } = await exec(javaBin(), ['-jar', jar, 'reset-password', email], { env: backendEnv(pg, 0) });
  const m = stdout.match(/\/reset-password\/([A-Za-z0-9_-]+)/);
  if (!m) throw new Error(`reset-password printed no link:\n${stdout}`);
  return m[1];
}

// ---------- database snapshot, for routes with `isolate: true` ----------------------------------
/** Runs psql in the container with `input` on stdin; resolves with stdout. */
function psql(pg, input, extraArgs = []) {
  return new Promise((resolve, reject) => {
    const p = spawn('docker', ['exec', '-i', pg.name, 'psql', '-U', DB.user, '-d', DB.name, '-v', 'ON_ERROR_STOP=1', '-q', ...extraArgs]);
    let out = '';
    let err = '';
    p.stdout.on('data', (d) => (out += d));
    p.stderr.on('data', (d) => (err += d));
    p.on('exit', (code) => (code === 0 ? resolve(out) : reject(new Error(`psql failed: ${err}`))));
    p.stdin.end(input);
  });
}

/** The rows Flyway left after migrating (e.g. the Defaults Child fields), before anything is seeded. */
async function snapshotMigratedData(pg) {
  const { stdout } = await exec(
    'docker',
    ['exec', pg.name, 'pg_dump', '-U', DB.user, '-d', DB.name, '--data-only', '--exclude-table=flyway_schema_history'],
    { maxBuffer: 64 * 1024 * 1024 },
  );
  return stdout;
}

/** Empties every table but Flyway's history and puts the migrated rows back. */
async function restoreMigratedData(pg, snapshot) {
  await psql(
    pg,
    `DO $$ DECLARE t text; BEGIN
       SELECT string_agg(format('%I', tablename), ', ') INTO t FROM pg_tables
        WHERE schemaname = 'public' AND tablename <> 'flyway_schema_history';
       IF t IS NOT NULL THEN EXECUTE 'TRUNCATE ' || t || ' RESTART IDENTITY CASCADE'; END IF;
     END $$;`,
  );
  // Triggers off while the rows go back: they already carry their versions, and pg_dump's empty
  // search_path would break triggers that call unqualified functions (bump_version → version_seq).
  await psql(pg, `SET session_replication_role = replica;\n${snapshot}`);
}

// ---------- seeding through the real API -------------------------------------------------------
export const SEED = {
  member: { email: 'anna@example.com', password: 'password123', displayName: 'Анна', grammaticalGender: 'FEMININE' },
  secondMember: { email: 'boris@example.com', password: 'password123', displayName: 'Борис', grammaticalGender: 'MASCULINE' },
  children: [
    // Петя has no Child avatar: his initial shows.
    { name: 'Маша', color: 'coral', birthday: '2019-04-12', avatar: 'long' },
    { name: 'Петя', color: 'blue', birthday: null, avatar: null },
    { name: 'Соня', color: 'green', birthday: '2022-09-01', avatar: 'top-knot' },
  ],
  // Lists by Member: Борис's Private one never reaches Анна, whom every route is logged in as.
  // `isDefault`: one of the Default Shopping lists the bootstrap created; the seed fills it instead
  // of adding a namesake. Супермаркет loses its Default Categories in the seed (see `seed`), so it
  // stays the plain Shopping list most routes show; «Гипермаркет» is the one with Categories.
  // `pinned`: the pushing Member pins it to Home (#214), next to the Default lists the bootstrap
  // pinned for Анна.
  lists: {
    member: [
      {
        name: 'Супермаркет',
        isDefault: true,
        items: [
          'Молоко 3,2%',
          {
            text: 'Хлеб бородинский',
            description: 'Нарезанный, половинку. Если нет — любой ржаной https://shop.example.com/bread/borodinsky-nareznoy',
          },
          'Яйца, десяток',
          { text: 'Помидоры черри', done: true },
          { text: 'Сыр', done: true },
        ],
      },
      { name: 'Аптека', isDefault: true },
      {
        // Categories in walking order: «Еда», «Бытовая химия» (empty), then the Unnamed category.
        name: 'Гипермаркет',
        kind: 'SHOPPING',
        visibility: 'SHARED',
        pinned: true,
        unnamedCategoryPosition: 3,
        categories: [
          { name: 'Еда', position: 1 },
          { name: 'Бытовая химия', position: 2 },
        ],
        items: [
          { text: 'Молоко', category: 'Еда', description: '3,2%, можно без лактозы' },
          { text: 'Хлеб', category: 'Еда' },
          'Батарейки',
          { text: 'Яблоки', category: 'Еда', done: true },
          // Cleared: gone from the List, still in its Item history (suggested while typing «мо»).
          { text: 'Кокосовое молоко', category: 'Еда', cleared: true },
          { text: 'Морковь', category: 'Еда', cleared: true },
          { text: 'Моющее средство', category: 'Бытовая химия', cleared: true },
        ],
      },
      { name: 'Ремонт', kind: 'TODO', visibility: 'PRIVATE' },
      {
        name: 'Дела по дому',
        kind: 'TODO',
        visibility: 'SHARED',
        pinned: true,
        items: [
          'Поменять лампочку в коридоре',
          // Assignees (#85): after a Due date, after an overdue one, alone, and on a Done item.
          { text: 'Разобрать балкон', assignee: 'Борис' },
          // Repeats (#86): ↻ after a Due date with a time, and after an overdue one.
          { text: 'Записать Машу к стоматологу', description: 'Детская стоматология на Лесной, после 15:00', dueInDays: 1, dueTime: '15:00', repeat: 'WEEKLY', assignee: 'Борис' },
          // Overdue: a day that has passed, and a time of today that has.
          { text: 'Оплатить садик', dueInDays: -1, repeat: 'MONTHLY', assignee: 'Анна' },
          { text: 'Забрать посылку', dueInDays: 0, dueTime: '00:05' },
          { text: 'Купить подарок бабушке', dueInDays: 12 },
          { text: 'Оплатить интернет', done: true, dueInDays: -2, dueTime: '18:00', assignee: 'Анна' },
          { text: 'Вызвать сантехника', done: true, doneDaysAgo: 6 },
          { text: 'Помыть окна', done: true, doneDaysAgo: 8 },
          { text: 'Сдать батарейки в переработку', done: true, doneDaysAgo: 40 },
        ],
      },
      {
        name: 'Подарки',
        kind: 'WISH',
        visibility: 'SHARED',
        pinned: true,
        items: ['Самокат', { text: 'Набор фломастеров', done: true }],
      },
      { name: 'Книги', kind: 'WISH', visibility: 'SHARED' },
    ],
    secondMember: [
      { name: 'Гараж', kind: 'TODO', visibility: 'SHARED' },
      { name: 'Подарок Анне', kind: 'TODO', visibility: 'PRIVATE' },
    ],
    // Child lists (`child`: the Child's name), on Маша's Child page; «Школа» pinned to Home too.
    children: [
      {
        child: 'Маша',
        name: 'Школа',
        kind: 'TODO',
        visibility: 'SHARED',
        pinned: true,
        items: ['Купить тетради в клетку', 'Сдать деньги на экскурсию', { text: 'Подписать дневник', done: true }],
      },
      { child: 'Маша', name: 'Желания', kind: 'WISH', visibility: 'SHARED', items: ['Кукольный домик'] },
    ],
  },
  extraChildFields: [{ name: 'Размер обуви', valueType: 'TEXT', position: 3 }, { name: 'Последний визит к врачу', valueType: 'DATE', position: 4 }],
  // Child field values by Child: [Child field, value] entries in the order saved. Маша has a value
  // for every field («Размер обуви» saved twice: the profile shows the latest); Петя and Соня none.
  childFieldValues: {
    Маша: [
      ['Вес', '25 кг'],
      ['Рост', '121 см'],
      ['Размер обуви', '30'],
      ['Размер обуви', '31'],
      ['Последний визит к врачу', '2026-10-03'],
    ],
  },
  /** The Family's Medicines (ticket #130). */
  medicines: ['Ибупрофен 20 мг/мл', 'Парацетамол 120 мг/5 мл'],
  /**
   * Illnesses on Маша's Medical card, each with its Temperatures (`[daysAgo, time or null, °C]`)
   * and Medicine doses (`[daysAgo, time or null, Medicine, amount, °C or null]`). «ОРВИ» had one
   * yesterday, so a new Temperature or dose joins it. `kind` CONDITION with a `position` makes a
   * Condition; `ended` an Ended one (ticket #132).
   */
  illnesses: {
    Маша: [
      {
        name: 'ОРВИ',
        description: 'Лечим дома, педиатр — в пятницу',
        temperatures: [
          [2, '20:00', 38.5],
          [1, '08:00', 37.8],
          [1, '22:00', 38.2],
          [1, null, 37.4],
        ],
        doses: [
          [2, '20:00', 'Ибупрофен 20 мг/мл', '5 мл', 38.5],
          [1, '22:00', 'Парацетамол 120 мг/5 мл', '1 таблетка', null],
        ],
        noteEvents: [[1, null, 'Сходили к доктору']],
      },
      { name: 'Отит', temperatures: [[400, '09:30', 37.6]] },
      {
        name: 'Зрение',
        kind: 'CONDITION',
        position: 1,
        temperatures: [],
        noteEvents: [[60, '10:00', 'Окулист: −0,5, очки не нужны']],
      },
      { name: 'Зубы', kind: 'CONDITION', position: 2, temperatures: [] },
      { name: 'Ангина', ended: true, temperatures: [[30, '21:00', 39.1], [28, '09:00', 37.2]] },
      {
        name: 'Аденоиды',
        kind: 'CONDITION',
        position: 3,
        ended: true,
        temperatures: [],
        noteEvents: [[200, null, 'ЛОР: удалять не нужно']],
      },
    ],
  },
};

/**
 * Documents on Маша's card (ticket #133), newest first: a photo of a doctor's report (drawn on a
 * canvas, a PNG), a PDF, and one whose file the store has lost (`lost`: its row only, put straight
 * in the database), which opens as «Файл недоступен». `event`: the title of the Note on «ОРВИ» the
 * Document belongs to (ticket #134).
 */
SEED.documents = [
  {
    title: 'Заключение ЛОРа',
    daysAgo: 1,
    kind: 'photo',
    description: 'Повторный приём через неделю',
    event: 'Сходили к доктору',
  },
  { title: 'Общий анализ крови', daysAgo: 12, kind: 'pdf' },
  { title: 'Выписка из поликлиники', daysAgo: 400, kind: 'pdf', lost: true },
];

/** Calls the API from inside the page, the way the app does (same origin, XSRF header). */
async function api(page, method, url, body) {
  return page.evaluate(
    async ({ method, url, body }) => {
      if (!document.cookie.includes('XSRF-TOKEN=')) await fetch('/api/auth/session');
      const xsrf = decodeURIComponent((document.cookie.match(/XSRF-TOKEN=([^;]+)/) || [])[1] || '');
      const r = await fetch(url, {
        method,
        credentials: 'same-origin',
        headers: { 'Content-Type': 'application/json', 'X-XSRF-TOKEN': xsrf },
        body: body === undefined ? undefined : JSON.stringify(body),
      });
      const text = await r.text();
      if (!r.ok) throw new Error(`${method} ${url} -> ${r.status} ${text}`);
      return text ? JSON.parse(text) : null;
    },
    { method, url, body },
  );
}

/**
 * Registered OAuth clients for the consent screen (spec #167): claude.ai, ChatGPT, and the loopback
 * Claude Code and Codex, as {claudeClient}, {chatGptClient}, {claudeCodeClient}, {codexClient}.
 */
async function registerAssistantClients(page) {
  const register = async (name, redirect) =>
    (await api(page, 'POST', '/oauth2/register', { client_name: name, redirect_uris: [redirect] })).client_id;
  return {
    claudeClient: await register('claudeai', 'https://claude.ai/api/mcp/auth_callback'),
    chatGptClient: await register('ChatGPT', 'https://chatgpt.com/connector_platform_oauth_redirect'),
    claudeCodeClient: await register('Claude Code (family)', 'http://localhost:53124/callback'),
    codexClient: await register('Codex', 'http://127.0.0.1:61000/callback'),
  };
}

/** The day `days` days from today (`YYYY-MM-DD`) on the run's clock and calendar (the browser's). */
function dayFromToday(days) {
  return localDate(shotNow() + days * 86_400_000);
}

/**
 * Creates Lists, their `categories` (`{name, position}`) and their `items` in that order, through
 * the sync push as the Member logged in on `page`. An Item is its text, or `{text, description?,
 * category?, dueInDays?, dueTime?, repeat?, assignee?, done?, doneDaysAgo?, cleared?}` (`category` a Category's name;
 * `dueInDays` a todo item's Due date that many days from today, with `dueTime` `HH:MM`;
 * `repeat` a todo item's Repeat (`DAILY` … `YEARLY`, with a Due date); `assignee` a todo item's Assignee, a Member's name; Done ones ticked in the
 * same order; `doneDaysAgo` moves a Done one's Done time that many days back, straight in the
 * database, since the server stamps it itself; cleared ones deleted after, so only the Item
 * history keeps their names). A List with `isDefault`
 * is not created: its Items go into the Default List of that name, whose id is in `defaults`
 * (name → id).
 */
async function pushLists(page, pg, lists, defaults = {}) {
  const doneEarlier = [];
  // Members by name, for Assignees: pulled only when an Item has one.
  const assigned = lists.some(({ items = [] }) => items.some((item) => item.assignee));
  const members = assigned ? (await api(page, 'GET', '/api/sync/pull?since=0')).changes.filter((c) => c.table === 'member') : [];
  const memberId = (name) => {
    const member = members.find((c) => c.fields.displayName === name);
    if (!member) throw new Error(`seed lists: no Member «${name}»`);
    return member.id;
  };
  const operations = lists.flatMap(({ items = [], categories = [], isDefault = false, pinned = false, ...fields }) => {
    if (isDefault && !defaults[fields.name]) throw new Error(`seed lists: no Default List «${fields.name}»`);
    const listId = isDefault ? defaults[fields.name] : crypto.randomUUID();
    const categoryIds = Object.fromEntries(categories.map(({ name }) => [name, crypto.randomUUID()]));
    const added = items.map((item) => ({ id: crypto.randomUUID(), ...(typeof item === 'string' ? { text: item } : item) }));
    doneEarlier.push(...added.filter((item) => item.doneDaysAgo));
    return [
      ...(isDefault ? [] : [{ table: 'list', id: listId, op: 'upsert', fields }]),
      ...(pinned ? [{ table: 'pin', id: crypto.randomUUID(), op: 'upsert', fields: { listId } }] : []),
      ...categories.map(({ name, position }) => ({
        table: 'category',
        id: categoryIds[name],
        op: 'upsert',
        fields: { listId, name, position },
      })),
      ...added.map(({ id, text, description, category, dueInDays, dueTime, repeat, assignee }) => ({
        table: 'item',
        id,
        op: 'upsert',
        fields: {
          listId,
          text,
          description,
          ...(category && { categoryId: categoryIds[category] }),
          ...(dueInDays !== undefined && { dueDate: dayFromToday(dueInDays), ...(dueTime && { dueTime }) }),
          ...(repeat && { repeat }),
          ...(assignee && { assigneeId: memberId(assignee) }),
        },
      })),
      ...added.filter((item) => item.done).map(({ id }) => ({ table: 'item', id, op: 'upsert', fields: { done: true } })),
      ...added.filter((item) => item.cleared).map(({ id }) => ({ table: 'item', id, op: 'delete' })),
    ];
  });
  const pushed = await api(page, 'POST', '/api/sync/push', { operations });
  if (pushed.results.some((r) => r.status !== 'applied')) throw new Error(`seed lists: ${JSON.stringify(pushed.results)}`);
  for (const { id, doneDaysAgo } of doneEarlier) {
    // The run's now, not the database's: a dated run's clock is not PostgreSQL's.
    const now = new Date(shotNow()).toISOString();
    await psql(pg, `UPDATE item SET done_at = '${now}'::timestamptz - make_interval(days => ${Number(doneDaysAgo)}) WHERE id = '${id}';`);
  }
}

/**
 * The Default Shopping lists the bootstrap created (name → id), after deleting Супермаркет's
 * Default Categories, so it stays the plain Shopping list most routes show.
 */
async function prepareDefaultLists(page) {
  const { changes } = await api(page, 'GET', '/api/sync/pull?since=0');
  const defaults = Object.fromEntries(changes.filter((c) => c.table === 'list').map((c) => [c.fields.name, c.id]));
  const operations = changes
    .filter((c) => c.table === 'category' && c.fields.listId === defaults['Супермаркет'])
    .map(({ id }) => ({ table: 'category', id, op: 'delete' }));
  const pushed = await api(page, 'POST', '/api/sync/push', { operations });
  if (pushed.results.some((r) => r.status !== 'applied')) throw new Error(`seed defaults: ${JSON.stringify(pushed.results)}`);
  return defaults;
}

/**
 * The Child field values of `SEED.childFieldValues`: an entry per value, in order (a Child field
 * named twice for a Child gets a timeline, the last one being the latest). Children and Child
 * fields are found by name in a pull, since the Default Child fields have server-made ids.
 */
async function pushChildFieldValues(page) {
  const { changes } = await api(page, 'GET', '/api/sync/pull?since=0');
  const idOf = (table, name) => changes.find((c) => c.table === table && c.fields.name === name).id;
  const operations = Object.entries(SEED.childFieldValues).flatMap(([child, values]) =>
    values.map(([field, value]) => ({
      table: 'child_field_value',
      id: crypto.randomUUID(),
      op: 'upsert',
      fields: { childId: idOf('child', child), childFieldId: idOf('child_field', field), value },
    })),
  );
  const pushed = await api(page, 'POST', '/api/sync/push', { operations });
  if (pushed.results.some((r) => r.status !== 'applied')) throw new Error(`seed values: ${JSON.stringify(pushed.results)}`);
}

/**
 * `SEED.medicines`, then the Illnesses of `SEED.illnesses` on the Children's Medical cards, each
 * with its Description and events (Temperatures, doses, Notes).
 */
async function pushIllnesses(page, childIds) {
  // The ids of the Notes, by title, for Documents that belong to one (`SEED.documents`' `event`).
  const noteIds = {};
  const medicineIds = Object.fromEntries(SEED.medicines.map((name) => [name, crypto.randomUUID()]));
  const medicines = SEED.medicines.map((name) => ({
    table: 'medicine',
    id: medicineIds[name],
    op: 'upsert',
    fields: { name },
  }));
  const operations = medicines.concat(Object.entries(SEED.illnesses).flatMap(([child, illnesses]) =>
    illnesses.flatMap(({
      name,
      description = null,
      kind = 'ILLNESS',
      position = null,
      ended = false,
      temperatures,
      doses = [],
      noteEvents = [],
    }) => {
      const illnessId = crypto.randomUUID();
      return [
        {
          table: 'illness',
          id: illnessId,
          op: 'upsert',
          fields: { childId: childIds[child], kind, name, description, position },
        },
        ...(ended
          ? [{ table: 'illness', id: illnessId, op: 'upsert', fields: { ended: true } }]
          : []),
        ...temperatures.map(([daysAgo, time, temperature]) => ({
          table: 'illness_event',
          id: crypto.randomUUID(),
          op: 'upsert',
          fields: { illnessId, kind: 'TEMPERATURE', date: dayFromToday(-daysAgo), time, temperature },
        })),
        ...doses.map(([daysAgo, time, medicine, amount, temperature]) => ({
          table: 'illness_event',
          id: crypto.randomUUID(),
          op: 'upsert',
          fields: {
            illnessId,
            kind: 'MEDICINE_DOSE',
            date: dayFromToday(-daysAgo),
            time,
            medicineId: medicineIds[medicine],
            amount,
            temperature,
          },
        })),
        ...noteEvents.map(([daysAgo, time, title]) => ({
          table: 'illness_event',
          id: (noteIds[title] = crypto.randomUUID()),
          op: 'upsert',
          fields: { illnessId, kind: 'NOTE', date: dayFromToday(-daysAgo), time, title },
        })),
      ];
    }),
  ));
  const pushed = await api(page, 'POST', '/api/sync/push', { operations });
  if (pushed.results.some((r) => r.status !== 'applied')) throw new Error(`seed illnesses: ${JSON.stringify(pushed.results)}`);
  return noteIds;
}

/** Uploads `SEED.documents` to Маша's card through `POST /api/documents`, as the app does. */
async function uploadDocuments(page, pg, childIds, noteIds) {
  for (const { title, daysAgo, kind, description = '', lost = false, event } of SEED.documents) {
    const illnessEventId = event === undefined ? undefined : noteIds[event];
    const id = crypto.randomUUID();
    const date = dayFromToday(-daysAgo);
    if (lost) {
      await psql(
        pg,
        `INSERT INTO document (id, child_id, title, date, content_type, size)
         VALUES ('${id}', '${childIds['Маша']}', '${title}', '${date}', 'application/pdf', 182044);`,
      );
      continue;
    }
    await page.evaluate(
      async ({ id, childId, illnessEventId, title, date, description, kind }) => {
        let file;
        if (kind === 'photo') {
          // A photographed page: paper, a heading and lines of text.
          const canvas = document.createElement('canvas');
          canvas.width = 900;
          canvas.height = 1200;
          const g = canvas.getContext('2d');
          g.fillStyle = '#f4f1ea';
          g.fillRect(0, 0, 900, 1200);
          g.fillStyle = '#222';
          g.font = 'bold 44px sans-serif';
          g.fillText('Заключение', 80, 140);
          for (let line = 0; line < 22; line += 1) g.fillRect(80, 220 + line * 40, 520 + ((line * 97) % 220), 8);
          const blob = await new Promise((resolve) => canvas.toBlob(resolve, 'image/png'));
          file = new File([blob], 'IMG_2041.png', { type: 'image/png' });
        } else {
          const text = 'BT /F1 24 Tf 72 720 Td (Complete blood count) Tj ET';
          const pdf = [
            '%PDF-1.4',
            '1 0 obj << /Type /Catalog /Pages 2 0 R >> endobj',
            '2 0 obj << /Type /Pages /Kids [3 0 R] /Count 1 >> endobj',
            '3 0 obj << /Type /Page /Parent 2 0 R /MediaBox [0 0 612 792] /Contents 4 0 R /Resources << /Font << /F1 5 0 R >> >> >> endobj',
            `4 0 obj << /Length ${text.length} >> stream\n${text}\nendstream endobj`,
            '5 0 obj << /Type /Font /Subtype /Type1 /BaseFont /Helvetica >> endobj',
            'trailer << /Root 1 0 R >>',
            '%%EOF',
          ].join('\n');
          file = new File([pdf], `${title}.pdf`, { type: 'application/pdf' });
        }
        const form = new FormData();
        form.append('id', id);
        form.append('childId', childId);
        if (illnessEventId) form.append('illnessEventId', illnessEventId);
        form.append('title', title);
        form.append('date', date);
        if (description) form.append('description', description);
        form.append('file', file);
        const xsrf = decodeURIComponent((document.cookie.match(/XSRF-TOKEN=([^;]+)/) || [])[1] || '');
        const r = await fetch('/api/documents', {
          method: 'POST',
          credentials: 'same-origin',
          headers: { 'X-XSRF-TOKEN': xsrf },
          body: form,
        });
        if (!r.ok) throw new Error(`POST /api/documents -> ${r.status} ${await r.text()}`);
      },
      { id, childId: childIds['Маша'], illnessEventId, title, date, description, kind },
    );
  }
}

async function seed(browser, baseUrl, pg) {
  log('seed: bootstrap Member, second Member via Invite, Children, Lists, Child fields, Child lists, Illnesses, Documents, active Invite');
  const ctx = await browser.newContext({ baseURL: baseUrl });
  const page = await ctx.newPage();
  await page.goto('/api/auth/session');
  await api(page, 'POST', '/api/auth/bootstrap', SEED.member);
  const defaults = await prepareDefaultLists(page);

  // Second Member: accept an Invite in a separate (logged-out) context.
  const inv1 = await api(page, 'POST', '/api/invites');
  const token1 = inv1.url.split('/invite/')[1];
  const ctx2 = await browser.newContext({ baseURL: baseUrl });
  const p2 = await ctx2.newPage();
  await p2.goto('/api/auth/session');
  await api(p2, 'POST', `/api/invites/by-token/${token1}/accept`, SEED.secondMember);
  await pushLists(p2, pg, SEED.lists.secondMember);
  await ctx2.close();
  await pushLists(page, pg, SEED.lists.member, defaults);

  // Children and Child fields are written only through the sync push (spec #3).
  const childIds = Object.fromEntries(SEED.children.map(({ name }) => [name, crypto.randomUUID()]));
  const operations = [
    ...SEED.children.map((fields) => ({ table: 'child', id: childIds[fields.name], op: 'upsert', fields })),
    ...SEED.extraChildFields.map((fields) => ({ table: 'child_field', id: crypto.randomUUID(), op: 'upsert', fields })),
  ];
  const pushed = await api(page, 'POST', '/api/sync/push', { operations });
  if (pushed.results.some((r) => r.status !== 'applied')) throw new Error(`seed: ${JSON.stringify(pushed.results)}`);
  // Child lists carry their Child's id, so they go after the Children.
  await pushLists(
    page,
    pg,
    SEED.lists.children.map(({ child, ...list }) => ({ ...list, childId: childIds[child] })),
  );
  await pushChildFieldValues(page);
  const noteIds = await pushIllnesses(page, childIds);
  await uploadDocuments(page, pg, childIds, noteIds);
  const inv2 = await api(page, 'POST', '/api/invites'); // stays active: shows in Settings, used as {inviteToken}
  const assistantClients = await registerAssistantClients(page);
  const storageState = await ctx.storageState();
  await ctx.close();
  return { storageState, inviteToken: inv2.url.split('/invite/')[1], ...assistantClients };
}

// ---------- shooting ---------------------------------------------------------------------------
/**
 * Step forms (JSON): {"click": sel}, {"tap": sel}, {"fill": sel, "value": str}, {"select": sel,
 * "value": option label}, {"press": key},
 * {"hover": sel}, {"waitFor": sel}, {"wait": ms}, {"eval": "js expression"}, {"scroll": sel}.
 * Selectors are Playwright selectors, e.g. `role=button[name="Добавить ребёнка"]`, `text=Дети`.
 * In a .mjs config a step may also be `async (page, ctx) => {...}`; `ctx.sql(input)` runs psql on
 * the database (for an `isolate` route's data no screen can make, e.g. a past year's Goal).
 */
async function runStep(page, step, ctx) {
  if (typeof step === 'function') return step(page, ctx);
  const t = { timeout: 10_000 };
  if (step.click) return page.locator(step.click).first().click(t);
  if (step.tap) return page.locator(step.tap).first().tap(t);
  if (step.fill) return page.locator(step.fill).first().fill(step.value ?? '', t);
  if (step.select) return page.locator(step.select).first().selectOption({ label: step.value }, t);
  if (step.press) return page.keyboard.press(step.press);
  if (step.hover) return page.locator(step.hover).first().hover(t);
  if (step.waitFor) return page.locator(step.waitFor).first().waitFor(t);
  if (step.scroll) return page.locator(step.scroll).first().scrollIntoViewIfNeeded(t);
  if (step.wait) return sleep(step.wait);
  if (step.eval) return page.evaluate(step.eval);
  throw new Error(`unknown step ${JSON.stringify(step)}`);
}

async function settle(page) {
  await page.waitForLoadState('networkidle', { timeout: 10_000 }).catch(() => {});
  await page.evaluate(() => document.fonts?.ready).catch(() => {});
  await sleep(300);
}

// Only the backend API (/api/...), not Vite's source modules such as /src/shared/api/client.ts.
const blockApi = (ctx) =>
  ctx.route((url) => url.pathname.startsWith('/api/'), (r) => r.abort('internetdisconnected'));

async function shootRoute(browser, baseUrl, route, state, variant, pg) {
  const { storageState, tokens } = state;
  const auth = route.auth ?? 'member';
  const ctx = await browser.newContext({
    ...VARIANTS[variant],
    baseURL: baseUrl,
    locale: 'ru-RU',
    timezoneId: 'Europe/Berlin',
    serviceWorkers: 'block',
    reducedMotion: 'reduce',
    storageState: auth === 'member' ? storageState : undefined,
    permissions: ['clipboard-read', 'clipboard-write'],
  });
  // A dated run: the device's clock starts at the run's now and runs on, as the backend's does.
  if (shotClockIsDated()) await ctx.clock.install({ time: shotNow() });
  // route.localStorage: {key: value} set before any app script runs (e.g. a stored theme choice).
  if (route.localStorage)
    await ctx.addInitScript((entries) => {
      for (const [k, v] of Object.entries(entries)) localStorage.setItem(k, v);
    }, route.localStorage);
  if (route.initScript) await ctx.addInitScript({ content: route.initScript });
  const page = await ctx.newPage();
  const consoleErrors = [];
  page.on('console', (m) => m.type() === 'error' && consoleErrors.push(m.text()));
  page.on('pageerror', (e) => consoleErrors.push(String(e)));
  const urlPath = route.path.replace(/\{(\w+)\}/g, (_, k) => {
    if (!tokens[k]) throw new Error(`no value for {${k}}`);
    return tokens[k];
  });
  const errors = [];
  try {
    if (route.offline === 'start') await blockApi(ctx);
    await page.goto(urlPath, { waitUntil: 'domcontentloaded' });
    await settle(page);
    if (route.offline === 'afterLoad') {
      await blockApi(ctx);
      await ctx.setOffline(true); // navigator.onLine = false + 'offline' event; the page stays loaded
    }
    for (const step of route.steps ?? []) {
      try {
        await runStep(page, step, { variant, ...VARIANTS[variant], sql: (input) => psql(pg, input) });
      } catch (e) {
        errors.push(`step ${JSON.stringify(step)}: ${e.message.split('\n')[0]}`);
        break;
      }
    }
    await settle(page);
    errors.push(...layoutProblems(await page.evaluate(collectLayout)));
  } catch (e) {
    errors.push(e.message.split('\n')[0]);
  }
  const file = path.join(outDir, `${route.name}--${variant}.png`);
  const shot = await page
    .screenshot({ path: file, fullPage: route.fullPage ?? true, animations: 'disabled' })
    .catch((e) => void errors.push(`screenshot: ${e.message}`));
  const finalUrl = page.url();
  await ctx.close();
  const preview = path.join(outDir, 'previews', path.basename(file));
  if (shot) await writePreview(browser, shot, preview).catch((e) => errors.push(`preview: ${e.message}`));
  const date = shotClockIsDated() ? { date: localDate(shotNow()) } : {};
  return { route: route.name, variant, ...date, file, ...(shot ? { preview } : {}), url: finalUrl.replace(baseUrl, ''), errors, consoleErrors };
}

// A shot at half its width and height, scaled by the browser itself (a canvas), so no image tool
// is needed: an agent reads it instead of the full PNG (a phone shot's 780px width becomes the
// screen's own 390, a desktop shot 640).
let previewPage = null;
async function writePreview(browser, png, file) {
  previewPage ??= await browser.newPage();
  const half = await previewPage.evaluate(async (src) => {
    const img = new Image();
    img.src = src;
    await img.decode();
    const canvas = document.createElement('canvas');
    canvas.width = Math.max(1, Math.round(img.naturalWidth / 2));
    canvas.height = Math.max(1, Math.round(img.naturalHeight / 2));
    const g = canvas.getContext('2d');
    g.imageSmoothingQuality = 'high';
    g.drawImage(img, 0, 0, canvas.width, canvas.height);
    return canvas.toDataURL('image/png').split(',')[1];
  }, `data:image/png;base64,${png.toString('base64')}`);
  fs.mkdirSync(path.dirname(file), { recursive: true });
  fs.writeFileSync(file, Buffer.from(half, 'base64'));
}

/** Writes the run's contact sheets (sheets.mjs) and returns their paths. */
async function writeSheets(browser, results) {
  const page = await browser.newPage({ viewport: { width: 1600, height: 900 } });
  const src = (file) => `data:image/png;base64,${fs.readFileSync(file).toString('base64')}`;
  const files = [];
  for (const sheet of planSheets(results)) {
    await page.setContent(sheetHtml(sheet, src), { waitUntil: 'load' });
    const file = sheetPath(outDir, sheet);
    fs.mkdirSync(path.dirname(file), { recursive: true });
    await page.locator('body').screenshot({ path: file });
    files.push(file);
  }
  await page.close();
  return files;
}

// ---------- main -------------------------------------------------------------------------------
let exitCode = 0;
try {
  for (const p of [worktree, path.join(worktree, 'backend', 'gradlew'), path.join(worktree, 'web', 'package.json')])
    if (!fs.existsSync(p)) throw new Error(`not a Family App worktree: ${p} missing`);
  await exec('docker', ['info']).catch(() => {
    throw new Error('Docker is not running');
  });

  // One run per date: the `--date` one (or the real clock), then each date a route has of its own.
  const runs = runsByDate(routes, args.date);
  setShotDate(runs[0].date);
  const [pg, jar] = await Promise.all([startPostgres(), buildBackend()]);
  let backend = await startBackend(jar, pg);
  const vite = await startVite(backend.port);
  const migrated = routes.some((r) => r.isolate) || runs.length > 1 ? await snapshotMigratedData(pg) : null;
  const browser = await chromium.launch({ channel: process.env.SHOOT_CHANNEL ?? 'chrome', headless: true });
  cleanups.push(() => browser.close());

  const needsReset = (list) => list.some((r) => r.path.includes('{resetToken}'));
  const seedState = async (list) => {
    const { storageState, ...tokens } = await seed(browser, vite.url, pg);
    if (needsReset(list)) tokens.resetToken = await createResetToken(jar, pg, SEED.secondMember.email);
    return { storageState, tokens };
  };

  const results = [];
  const shootAll = async (list, state) => {
    for (const route of list)
      for (const variant of variantNames) {
        // route.isolate: this route changes data, so every variant starts from a freshly seeded
        // database instead of the one the other routes share (a `fresh` one: from no data at all).
        let s = state;
        if (route.isolate) {
          await restoreMigratedData(pg, migrated);
          if (route.auth !== 'fresh') s = await seedState([route]);
        }
        const r = await shootRoute(browser, vite.url, route, s, variant, pg);
        results.push(r);
        log(`${r.errors.length ? 'WARN' : 'ok  '} ${path.basename(r.file)}  (${r.url})${r.errors.length ? '  ' + r.errors.join('; ') : ''}`);
      }
  };

  const shootRun = async (list) => {
    // 1. Routes that need a fresh installation (/setup) go first, before anything is seeded; the
    //    isolated ones (they register) after the others, then the database is emptied again.
    const fresh = list.filter((r) => r.auth === 'fresh');
    await shootAll(fresh.filter((r) => !r.isolate), { tokens: {} });
    if (fresh.some((r) => r.isolate)) {
      await shootAll(fresh.filter((r) => r.isolate), { tokens: {} });
      await restoreMigratedData(pg, migrated);
    }
    // 2. Seed, then the routes that only read; isolated routes reseed per variant, so they go last.
    const shared = list.filter((r) => r.auth !== 'fresh' && !r.isolate);
    const isolated = list.filter((r) => r.auth !== 'fresh' && r.isolate);
    if (shared.length) await shootAll(shared, await seedState(shared));
    await shootAll(isolated, null);
  };

  for (const [i, run] of runs.entries()) {
    if (i > 0) {
      // Another date: the backend restarts on the same port (Vite proxies to it) with its clock
      // there, on the database as Flyway left it, so the seed is dated by the new clock.
      log(`run ${i + 1}/${runs.length}: ${run.date ?? 'today'}, ${run.routes.length} route(s)`);
      await backend.proc.stop();
      await restoreMigratedData(pg, migrated);
      setShotDate(run.date);
      backend = await startBackend(jar, pg, backend.port);
    }
    await shootRun(run.routes);
  }
  fs.writeFileSync(path.join(outDir, 'results.json'), JSON.stringify(results, null, 2));
  for (const file of await writeSheets(browser, results)) log(`sheet: ${file}`);
  if (args.gallery) {
    const file = writeGallery(outDir, routes, results, { date: args.date });
    log(`gallery: ${file}`);
  }
  const bad = results.filter((r) => r.errors.length);
  log(`done: ${results.length} screenshots in ${outDir}${bad.length ? `, ${bad.length} with step errors (see results.json)` : ''}`);
  if (bad.length) exitCode = 1;
} catch (e) {
  console.error(`shoot: ${e.message}`);
  exitCode = 1;
} finally {
  await cleanup();
}
process.exit(exitCode);
