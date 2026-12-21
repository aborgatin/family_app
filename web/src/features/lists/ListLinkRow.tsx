import { IconSquare, ListRow } from '@/shared/ui';
import { listIcon } from './listIcon';
import { listPath } from './listPaths';
import type { List } from './listTypes';

interface ListLinkRowProps {
  list: List;
  /** Each List's count of open Items (`useOpenItemCounts()`); `undefined` while it is read. */
  openCounts: ReadonlyMap<string, number> | undefined;
  /** Goes into the history entry of the List screen (`OPENED_FROM_HOME`). */
  state?: unknown;
  subtitle?: string;
  /** Where it goes instead of the List screen (a Goal list's Goal page). */
  to?: string;
  /** The name it shows instead of the List's (a Goal list's Goal). */
  title?: string;
}

/** A row opening a List's screen: its List icon, its name and its count of open Items. */
export function ListLinkRow({ list, openCounts, state, subtitle, to, title }: ListLinkRowProps) {
  return (
    <ListRow
      to={to ?? listPath(list.id)}
      state={state}
      title={title ?? list.name}
      subtitle={subtitle}
      leading={<IconSquare {...listIcon(list)} />}
      value={openCounts === undefined ? undefined : (openCounts.get(list.id) ?? 0)}
    />
  );
}
