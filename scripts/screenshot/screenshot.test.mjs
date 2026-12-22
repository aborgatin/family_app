// Self-test of the screenshot script's parts that need no browser or services: the run's dates
// (dates.mjs), the gallery page (gallery.mjs) and the layout check (layout.mjs). Run by
// scripts/screenshot-test.sh.
import { test } from 'node:test';
import assert from 'node:assert/strict';
import { checkDate, localDateTime, runsByDate, setShotDate, shotClockIsDated, shotNow, zonedInstant } from './dates.mjs';
import { galleryHtml, groupOf } from './gallery.mjs';
import { layoutProblems } from './layout.mjs';

test('checkDate takes real calendar days only', () => {
  assert.equal(checkDate('2027-11-05', '--date'), '2027-11-05');
  for (const bad of ['2027-02-30', '2027-13-01', '27-11-05', '2027-11-5', 'tomorrow', undefined])
    assert.throws(() => checkDate(bad, '--date'), /--date: expected a date YYYY-MM-DD/);
});

test('zonedInstant is 10:00 in Berlin, in summer and in winter time', () => {
  assert.equal(new Date(zonedInstant('2027-06-18')).toISOString(), '2027-06-18T08:00:00.000Z');
  assert.equal(new Date(zonedInstant('2027-11-05')).toISOString(), '2027-11-05T09:00:00.000Z');
  assert.equal(localDateTime(zonedInstant('2027-03-28', '10:00')), '2027-03-28T10:00:00');
});

test('a dated clock starts at that day 10:00 and runs on; null is the real clock', () => {
  setShotDate('2027-06-18');
  assert.ok(shotClockIsDated());
  const at = shotNow() - zonedInstant('2027-06-18');
  assert.ok(at >= 0 && at < 1000, `${at} ms after 10:00`);
  setShotDate(null);
  assert.ok(!shotClockIsDated());
  assert.ok(Math.abs(shotNow() - Date.now()) < 1000);
});

test('runsByDate: the default date first, a route with its own date in a run of its own', () => {
  const routes = [{ name: 'a' }, { name: 'b', date: '2027-11-05' }, { name: 'c' }, { name: 'd', date: '2027-06-18' }];
  assert.deepEqual(
    runsByDate(routes, '2027-06-18').map(({ date, routes }) => [date, routes.map((r) => r.name)]),
    [['2027-06-18', ['a', 'c', 'd']], ['2027-11-05', ['b']]],
  );
  assert.deepEqual(
    runsByDate([{ name: 'b', date: '2027-11-05' }]).map(({ date }) => date),
    ['2027-11-05'],
    'no run for a default date no route uses',
  );
});

test('the gallery groups by `group`, else the name before the first dash', () => {
  assert.equal(groupOf({ name: 'goal-steps', group: 'Goals: a Goal' }), 'Goals: a Goal');
  assert.equal(groupOf({ name: 'list-todo-empty' }), 'list');
  assert.equal(groupOf({ name: 'home' }), 'home');
});

test('the gallery page: every shot by relative path, groups in order, tabs for the variants shot', () => {
  const routes = [
    { name: 'home' },
    { name: 'goals-new', group: 'Goals: <sheet>', description: 'A "Number" Goal' },
    { name: 'home-empty' },
    { name: 'not-shot' },
  ];
  const shot = (route, variant, errors = []) => ({ route, variant, file: `/out/${route}--${variant}.png`, errors });
  const results = [
    shot('home', 'mobile-light'),
    shot('home', 'desktop-dark'),
    shot('goals-new', 'mobile-light', ['step {"click":"x"}: timeout']),
    shot('goals-new', 'desktop-dark'),
    shot('home-empty', 'mobile-light'),
    shot('home-empty', 'desktop-dark'),
  ];
  const html = galleryHtml(routes, results, '/out', { date: '2027-06-18' });
  for (const r of results) assert.ok(html.includes(`src="${r.route}--${r.variant}.png"`), r.file);
  assert.ok(!html.includes('/out/'), 'image paths are relative');
  assert.ok(!/(src|href)="(https?:)?\/\//.test(html), 'nothing from the network');
  assert.ok(html.indexOf('>home <span') < html.indexOf('>Goals: &lt;sheet&gt; <span'), 'groups in route order');
  assert.ok(html.includes('<span class="count">2</span>'), 'home and home-empty share a group');
  assert.ok(html.includes('A &quot;Number&quot; Goal'), 'description, escaped');
  assert.ok(!html.includes('not-shot'), 'a route without shots is left out');
  assert.ok(html.includes('⚠ step {&quot;click&quot;:&quot;x&quot;}: timeout'), 'step errors show');
  assert.ok(html.includes('shot as on 2027-06-18'));
  assert.deepEqual([...html.matchAll(/role="tab" data-variant="([\w-]+)"/g)].map((m) => m[1]), ['mobile-light', 'desktop-dark']);
});

test('layoutProblems: a page wider than the screen', () => {
  assert.deepEqual(layoutProblems({ viewportWidth: 390, scrollWidth: 390, fixed: [] }), []);
  assert.deepEqual(layoutProblems({ viewportWidth: 390, scrollWidth: 412, fixed: [] }), [
    'layout: the page is 412px wide on a 390px screen',
  ]);
});

test('layoutProblems: fixed elements covering each other', () => {
  const tabBar = { name: 'nav', x: 0, y: 780, w: 390, h: 64 };
  const toast = { name: 'div[role=status]', x: 16, y: 740, w: 358, h: 52 };
  const banner = { name: 'div.offline', x: 0, y: 0, w: 390, h: 40 };
  assert.deepEqual(layoutProblems({ viewportWidth: 390, scrollWidth: 390, fixed: [tabBar, banner] }), []);
  assert.deepEqual(layoutProblems({ viewportWidth: 390, scrollWidth: 390, fixed: [tabBar, toast, banner] }), [
    'layout: nav and div[role=status] cover each other (358×12px)',
  ]);
  const touching = { ...toast, y: 728 };
  assert.deepEqual(layoutProblems({ viewportWidth: 390, scrollWidth: 390, fixed: [tabBar, touching] }), []);
  // dnd-kit's live regions for screen readers, one per sortable list, at the same place.
  const hidden = { name: 'div[role=status]', x: 0, y: 0, w: 1, h: 1 };
  assert.deepEqual(layoutProblems({ viewportWidth: 390, scrollWidth: 390, fixed: [hidden, hidden, banner] }), []);
});
