import type { IconColor } from '@/shared/ui';
import { listIconColor, listIconPicture, type ListIconPicture } from './listIcons';
import type { List, ListKind } from './listTypes';

/** A List icon: a white picture on a coloured square (`IconSquare`). */
export interface ListIcon {
  icon: ListIconPicture;
  color: IconColor;
}

/** Each List kind's icon, which a List shows until one is chosen for it. */
const KIND_ICONS: Record<ListKind, ListIcon> = {
  SHOPPING: { icon: 'cart', color: 'green' },
  TODO: { icon: 'listChecks', color: 'blue' },
  WISH: { icon: 'gift', color: 'pink' },
};

/** The List kind's icon, which a List without one of its own shows. */
export function kindIcon(kind: ListKind): ListIcon {
  return KIND_ICONS[kind];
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
