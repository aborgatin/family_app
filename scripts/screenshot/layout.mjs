// The layout faults a screenshot can't be trusted to show at a glance: a page wider than the
// screen (a sideways scroll on a phone), and fixed elements (the tab bar, a toast, the offline
// banner) covering each other. shoot.mjs runs collectLayout in the page after the route's steps
// and reports each problem as a step error, so the run exits 1.

// Runs in the browser (page.evaluate): the viewport and scroll widths, and the box of each
// visible outermost fixed element. A see-through wrapper that lets taps through (a toast's
// full-width positioner) counts as the boxes of its children, which are what shows. Overlays
// covering most of the screen (a sheet's backdrop) are left out, and so is every fixed element
// while a dialog is open: a dialog covers on purpose.
export function collectLayout() {
  const viewportWidth = window.innerWidth;
  const scrollWidth = document.documentElement.scrollWidth;
  if (document.querySelector('[role="dialog"], [role="alertdialog"]')) return { viewportWidth, scrollWidth, fixed: [] };
  const screen = window.innerWidth * window.innerHeight;
  const isFixed = (el) => getComputedStyle(el).position === 'fixed';
  const seeThrough = (style) =>
    style.pointerEvents === 'none' &&
    style.backgroundColor === 'rgba(0, 0, 0, 0)' &&
    style.backgroundImage === 'none' &&
    parseFloat(style.borderTopWidth) + parseFloat(style.borderBottomWidth) === 0;
  const fixed = [];
  const add = (el) => {
    const style = getComputedStyle(el);
    if (style.visibility === 'hidden' || style.opacity === '0' || style.display === 'none') return;
    if (seeThrough(style)) {
      for (const child of el.children) add(child);
      return;
    }
    const r = el.getBoundingClientRect();
    // 1×1px is text for screen readers only (dnd-kit's live region, one per SortableList).
    if (r.width <= 1 || r.height <= 1 || r.width * r.height >= 0.9 * screen) return;
    const role = el.getAttribute('role');
    const label = el.getAttribute('aria-label');
    const name = el.tagName.toLowerCase() + (role ? `[role=${role}]` : '') + (label ? `[aria-label=${label}]` : '');
    fixed.push({ name, x: r.x, y: r.y, w: r.width, h: r.height });
  };
  for (const el of document.body.querySelectorAll('*')) {
    if (!isFixed(el)) continue;
    let outer = el.parentElement;
    while (outer && !isFixed(outer)) outer = outer.parentElement;
    if (!outer) add(el);
  }
  return { viewportWidth, scrollWidth, fixed };
}

// Pure: the problems in what collectLayout found, as lines for the run's errors. A 1×1px box is text
// for screen readers only (dnd-kit's live region, one per sortable list): it covers nothing.
export function layoutProblems({ viewportWidth, scrollWidth, fixed: boxes }) {
  const problems = [];
  const fixed = boxes.filter((box) => box.w > 1 || box.h > 1);
  if (scrollWidth > viewportWidth) problems.push(`layout: the page is ${scrollWidth}px wide on a ${viewportWidth}px screen`);
  for (let i = 0; i < fixed.length; i++)
    for (let j = i + 1; j < fixed.length; j++) {
      const a = fixed[i];
      const b = fixed[j];
      const w = Math.min(a.x + a.w, b.x + b.w) - Math.max(a.x, b.x);
      const h = Math.min(a.y + a.h, b.y + b.h) - Math.max(a.y, b.y);
      if (w >= 1 && h >= 1) problems.push(`layout: ${a.name} and ${b.name} cover each other (${Math.round(w)}×${Math.round(h)}px)`);
    }
  return problems;
}
