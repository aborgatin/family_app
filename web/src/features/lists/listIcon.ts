import type { IconColor, IconName } from '@/shared/ui';
import type { List, ListKind } from './listTypes';

/** A List icon: a white picture on a coloured square (`IconSquare`). */
export interface ListIcon {
  icon: IconName;
  color: IconColor;
}

/** Each List kind's icon, which a List shows until one is chosen for it. */
const KIND_ICONS: Record<ListKind, ListIcon> = {
  SHOPPING: { icon: 'cart', color: 'green' },
  TODO: { icon: 'listChecks', color: 'blue' },
  WISH: { icon: 'gift', color: 'pink' },
};

/** The icon a List is shown with: for now always its List kind's. */
export function listIcon(list: Pick<List, 'kind'>): ListIcon {
  return KIND_ICONS[list.kind];
}
