import type { NavMenuItem } from './NavMenu';

/** The small menu of `NavMenu` and `RowContextMenu`. */
export const MENU =
  'z-50 min-w-48 rounded-lg border border-separator bg-cell p-1 text-body shadow-xl';

/** An entry of it: 44px tall on touch, red when it deletes something. */
export function menuItemClasses(item: NavMenuItem): string {
  return (
    'flex cursor-pointer items-center rounded-md px-3 py-1.5 outline-none ' +
    'select-none pointer-coarse:min-h-11 data-highlighted:bg-accent ' +
    'data-highlighted:text-on-accent ' +
    ('destructive' in item && item.destructive === true ? 'text-destructive' : 'text-label')
  );
}
