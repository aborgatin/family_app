// The contact sheets every run writes: <out>/sheets/<variant>-<n>.png, several previews side by side,
// each under its route's name, so an agent looks at a set of screens in one image. No Playwright
// here, so screenshot.test.mjs can load it.
import path from 'node:path';

// As wide as an agent sees an image without it being scaled down: about 1560 px.
const LAYOUTS = {
  mobile: { width: 390, height: 844, columns: 4, perSheet: 8 },
  desktop: { width: 640, height: 400, columns: 2, perSheet: 6 },
};
const GAP = 8;

/** The sheets of a run: `{name, layout, shots}`, by variant, the shots in the order they came. */
export function planSheets(results) {
  const shots = results.filter((r) => r.preview);
  return [...new Set(shots.map((r) => r.variant))].flatMap((variant) => {
    const layout = LAYOUTS[variant.split('-')[0]];
    const own = shots.filter((r) => r.variant === variant);
    return Array.from({ length: Math.ceil(own.length / layout.perSheet) }, (_, i) => ({
      name: `${variant}-${i + 1}.png`,
      layout,
      shots: own.slice(i * layout.perSheet, (i + 1) * layout.perSheet),
    }));
  });
}

const escape = (text) => text.replace(/[&<>"]/g, (c) => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;' })[c]);

/**
 * The page a sheet is a screenshot of; `src(file)` is an image's address. A shot taller than the
 * screen is cut there, and its label says so.
 */
export function sheetHtml({ layout, shots }, src) {
  const cells = shots
    .map((shot) => {
      const name = `${shot.route}${shot.errors?.length ? ' ⚠' : ''}`;
      return `<figure><figcaption>${escape(name)}<span hidden> (cut)</span></figcaption><div><img src="${src(shot.preview)}" alt=""></div></figure>`;
    })
    .join('');
  return `<!DOCTYPE html><meta charset="utf-8"><style>
  body { margin: 0; padding: ${GAP}px; width: max-content; background: #888; font: bold 15px/22px sans-serif; color: #000;
    display: grid; gap: ${GAP}px; grid-template-columns: repeat(${Math.min(layout.columns, shots.length)}, ${layout.width}px); }
  figure { margin: 0; }
  figcaption { background: #ff0; padding: 0 6px; overflow: hidden; white-space: nowrap; }
  div { max-height: ${layout.height}px; overflow: hidden; }
  img { display: block; width: ${layout.width}px; }
</style>${cells}<script>
  addEventListener('load', () => {
    for (const box of document.querySelectorAll('div'))
      box.parentElement.querySelector('span').hidden = box.scrollHeight <= box.clientHeight;
  });
</script>`;
}

export const sheetPath = (outDir, { name }) => path.join(outDir, 'sheets', name);
