import type { IconValue } from '@/shared/ui';
import { listIconColor, listIconPicture, type ListIconPicture } from './listIconSets';
import type { List, ListKind } from './listTypes';

/** A List icon: a white picture on a coloured square (`IconSquare`). */
export type ListIcon = IconValue<ListIconPicture>;

/**
 * Each List kind's icon, which a List shows until one is chosen for it; `none` the new List
 * sheet's while no kind is chosen yet (a Child list's).
 */
const KIND_ICONS: Record<ListKind | 'none', ListIcon> = {
  SHOPPING: { icon: 'cart', color: 'green' },
  TODO: { icon: 'listChecks', color: 'blue' },
  WISH: { icon: 'gift', color: 'pink' },
  none: { icon: 'listChecks', color: 'grey' },
};

/** The List kind's icon, which a List without one of its own shows; grey with no kind yet. */
export function kindIcon(kind: ListKind | undefined): ListIcon {
  return KIND_ICONS[kind ?? 'none'];
}

/**
 * The icon a List is shown with: its own picture and colour (ticket #212), each its kind's while
 * it has none, or one this build doesn't know (from a newer app).
 */
export function listIcon(list: Pick<List, 'kind' | 'icon' | 'iconColor'>): ListIcon {
  const kind = KIND_ICONS[list.kind];
  return {
    icon: listIconPicture(list.icon) ?? kind.icon,
    color: listIconColor(list.iconColor) ?? kind.color,
  };
}
