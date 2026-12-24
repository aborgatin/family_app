import type { NavMenuItem } from './NavMenu';

/** The small menu of `NavMenu`, `RowContextMenu` and `MenuChip`. */
export const MENU =
  'z-50 min-w-48 rounded-lg border border-separator bg-cell p-1 text-body shadow-xl';

/** What every entry of it has: 44px tall on touch, the accent colour when highlighted. */
export const MENU_ITEM =
  'flex cursor-pointer items-center rounded-md py-1.5 outline-none select-none ' +
  'pointer-coarse:min-h-11 data-highlighted:bg-accent data-highlighted:text-on-accent';

/** An entry of `NavMenu` and `RowContextMenu`: red when it deletes something. */
export function menuItemClasses(item: NavMenuItem): string {
  return (
    `${MENU_ITEM} px-3 ` +
    ('destructive' in item && item.destructive === true ? 'text-destructive' : 'text-label')
  );
}
