// `--gallery`: <out>/index.html, one self-contained page (no network, relative image paths) with
// every shot of the run, grouped by the routes' `group` (else the route name's first word), a
// switch for the four variants, and each shot full size on a click. No Playwright here, so
// screenshot.test.mjs can load it.
import fs from 'node:fs';
import path from 'node:path';

export const VARIANT_LABELS = {
  'mobile-light': 'Phone · light',
  'mobile-dark': 'Phone · dark',
  'desktop-light': 'Desktop · light',
  'desktop-dark': 'Desktop · dark',
};

/** A route's group: its `group`, else its name up to the first `-` (`list-todo` → `list`). */
export const groupOf = (route) => route.group ?? route.name.split('-')[0];

const escape = (text) =>
  String(text).replace(/[&<>"']/g, (c) => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' })[c]);

/** `<file>` as a relative URL from the page, each path segment encoded. */
const href = (file) => file.split('/').map(encodeURIComponent).join('/');

/**
 * The page for `results` (shoot.mjs's, `{route, variant, file, errors}`) of `routes`, in the
 * routes' order, groups in the order their first route comes. `outDir`: where the page goes, the
 * images' paths are made relative to it. `meta`: `{date}` (the run's `--date`) for the heading.
 */
export function galleryHtml(routes, results, outDir, meta = {}) {
  const variants = Object.keys(VARIANT_LABELS).filter((v) => results.some((r) => r.variant === v));
  const groups = new Map();
  for (const route of routes) {
    const shots = results.filter((r) => r.route === route.name);
    if (!shots.length) continue;
    const group = groupOf(route);
    if (!groups.has(group)) groups.set(group, []);
    groups.get(group).push({ route, shots });
  }
  const card = ({ route, shots }) => {
    const images = variants
      .map((variant) => {
        const shot = shots.find((s) => s.variant === variant);
        if (!shot) return '';
        const src = href(path.relative(outDir, shot.file));
        const alt = `${route.name} — ${VARIANT_LABELS[variant]}`;
        const errors = shot.errors?.length
          ? `<p class="errors" title="${escape(shot.errors.join('\n'))}">⚠ ${escape(shot.errors[0])}</p>`
          : '';
        return `<div class="shot" data-variant="${variant}"><a href="${src}" data-full><img src="${src}" alt="${escape(alt)}" loading="lazy"></a>${errors}</div>`;
      })
      .join('');
    const date = route.date ? ` <span class="badge">${escape(route.date)}</span>` : '';
    const description = route.description ? `<p class="description">${escape(route.description)}</p>` : '';
    return `<figure class="card" id="${escape(route.name)}"><figcaption><a class="name" href="#${escape(route.name)}">${escape(route.name)}</a>${date}${description}</figcaption>${images}</figure>`;
  };
  const sections = [...groups]
    .map(
      ([group, cards], i) =>
        `<section><h2 id="group-${i + 1}">${escape(group)} <span class="count">${cards.length}</span></h2><div class="grid">${cards.map(card).join('')}</div></section>`,
    )
    .join('\n');
  const toc = [...groups.keys()].map((g, i) => `<a href="#group-${i + 1}">${escape(g)}</a>`).join('');
  const tabs = variants
    .map((v, i) => `<button type="button" role="tab" data-variant="${v}" aria-selected="${i === 0}">${VARIANT_LABELS[v]}</button>`)
    .join('');
  const shotCount = results.length;
  const failed = results.filter((r) => r.errors?.length).length;
  const subtitle = [
    `${groups.size} groups, ${[...groups.values()].flat().length} screens, ${shotCount} shots`,
    failed ? `${failed} with step errors` : '',
    meta.date ? `shot as on ${meta.date}` : '',
  ]
    .filter(Boolean)
    .join(' · ');
  return `<!DOCTYPE html>
<html lang="en" data-variant="${variants[0] ?? ''}">
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1">
<title>Screenshots</title>
<style>
  :root { color-scheme: light dark; --bg: #f6f6f4; --fg: #1d1d1b; --muted: #6b6b66; --card: #fff; --line: #deded8; --accent: #2f6fdf; --warn: #b3261e; }
  @media (prefers-color-scheme: dark) {
    :root { --bg: #141413; --fg: #ececea; --muted: #a3a39d; --card: #1f1f1d; --line: #34342f; --accent: #7fa8ff; --warn: #ff8a80; }
  }
  * { box-sizing: border-box; }
  body { margin: 0; background: var(--bg); color: var(--fg); font: 14px/1.45 -apple-system, BlinkMacSystemFont, "Segoe UI", Roboto, sans-serif; }
  header { position: sticky; top: 0; z-index: 2; background: var(--bg); border-bottom: 1px solid var(--line); padding: 12px 20px; }
  h1 { font-size: 18px; margin: 0 0 2px; }
  .sub { color: var(--muted); margin: 0 0 10px; }
  [role=tablist] { display: flex; flex-wrap: wrap; gap: 6px; }
  [role=tab] { font: inherit; color: var(--fg); background: var(--card); border: 1px solid var(--line); border-radius: 999px; padding: 4px 12px; cursor: pointer; }
  [role=tab][aria-selected=true] { background: var(--accent); border-color: var(--accent); color: var(--bg); }
  nav { display: flex; flex-wrap: wrap; gap: 4px 12px; margin-top: 8px; font-size: 13px; }
  nav a, .name { color: var(--accent); text-decoration: none; }
  main { padding: 8px 20px 40px; }
  h2 { font-size: 16px; margin: 24px 0 10px; scroll-margin-top: 130px; }
  .count { color: var(--muted); font-weight: normal; }
  .grid { display: grid; gap: 16px; grid-template-columns: repeat(auto-fill, minmax(var(--col), 1fr)); align-items: start; }
  html[data-variant^=mobile] { --col: 220px; }
  html[data-variant^=desktop] { --col: 420px; }
  .card { margin: 0; background: var(--card); border: 1px solid var(--line); border-radius: 10px; overflow: hidden; scroll-margin-top: 130px; }
  figcaption { padding: 8px 10px; border-bottom: 1px solid var(--line); }
  .name { font-family: ui-monospace, SFMono-Regular, Menlo, monospace; font-size: 13px; word-break: break-all; }
  .badge { font-size: 12px; color: var(--muted); border: 1px solid var(--line); border-radius: 4px; padding: 0 4px; }
  .description { margin: 2px 0 0; color: var(--muted); }
  .shot { display: none; }
  ${variants.map((v) => `html[data-variant="${v}"] .shot[data-variant="${v}"]`).join(',\n  ')} { display: block; }
  .shot a { display: block; max-height: 640px; overflow: hidden; }
  .shot img { display: block; width: 100%; height: auto; }
  .errors { margin: 0; padding: 6px 10px; color: var(--warn); font-size: 12px; border-top: 1px solid var(--line); }
  dialog { margin: 0; padding: 0; border: 0; inset: 0; width: 100%; height: 100%; max-width: none; max-height: none; background: transparent; }
  dialog::backdrop { background: rgba(0, 0, 0, .85); }
  dialog .frame { height: 100%; overflow: auto; text-align: center; cursor: zoom-out; padding: 40px 16px 16px; }
  dialog img { max-width: 100%; height: auto; }
  dialog p { position: fixed; top: 0; left: 0; right: 0; margin: 0; padding: 8px 16px; color: #fff; background: rgba(0, 0, 0, .6); font-size: 13px; }
</style>
</head>
<body>
<header>
<h1>Screenshots</h1>
<p class="sub">${escape(subtitle)}</p>
<div role="tablist" aria-label="Variant">${tabs}</div>
<nav aria-label="Groups">${toc}</nav>
</header>
<main>
${sections}
</main>
<dialog aria-label="Full size"><div class="frame"><p></p><img alt=""></div></dialog>
<script>
  const root = document.documentElement;
  const tabs = document.querySelectorAll('[role=tab]');
  const pick = (variant) => {
    if (![...tabs].some((t) => t.dataset.variant === variant)) return;
    root.dataset.variant = variant;
    tabs.forEach((t) => t.setAttribute('aria-selected', String(t.dataset.variant === variant)));
    try { localStorage.setItem('screenshots-variant', variant); } catch {}
  };
  tabs.forEach((t) => t.addEventListener('click', () => pick(t.dataset.variant)));
  try { pick(localStorage.getItem('screenshots-variant')); } catch {}
  const dialog = document.querySelector('dialog');
  const big = dialog.querySelector('img');
  document.addEventListener('click', (e) => {
    const link = e.target.closest('a[data-full]');
    if (!link) return;
    e.preventDefault();
    const img = link.querySelector('img');
    big.src = link.getAttribute('href');
    big.alt = img.alt;
    // Phone shots are at 2x: show them at the size the phone does.
    big.style.width = img.naturalWidth ? (link.closest('[data-variant^=mobile]') ? img.naturalWidth / 2 : img.naturalWidth) + 'px' : '';
    dialog.querySelector('p').textContent = img.alt + ' (click or Esc to close)';
    dialog.showModal();
  });
  dialog.addEventListener('click', () => dialog.close());
</script>
</body>
</html>
`;
}

/** Writes `galleryHtml(…)` to `<outDir>/index.html` and returns its path. */
export function writeGallery(outDir, routes, results, meta) {
  const file = path.join(outDir, 'index.html');
  fs.writeFileSync(file, galleryHtml(routes, results, outDir, meta));
  return file;
}
