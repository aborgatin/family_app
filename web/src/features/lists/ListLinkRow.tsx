import type { ParseKeys } from 'i18next';
import { useTranslation } from 'react-i18next';
import { IconSquare, ListRow, type IconBadge } from '@/shared/ui';
import { listIcon } from './listIcon';
import { listPath } from './listPaths';
import type { Visibility } from './listTypes';
import type { List } from './listTypes';
import { useListMenu } from './useListMenu';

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
  /**
   * Shows the List's Visibility: a badge on its List icon (a lock or two people), which VoiceOver
   * reads after the name («Личный» / «Общий»). In «Списки» and «Закреплённые», not on a Child page.
   */
  showVisibility?: boolean;
}

/** Each Visibility's badge on the List icon, and what VoiceOver reads for it. */
const VISIBILITY_BADGES: Record<Visibility, { badge: IconBadge; spoken: ParseKeys }> = {
  PRIVATE: { badge: 'private', spoken: 'lists.visibility.private' },
  SHARED: { badge: 'shared', spoken: 'lists.visibility.shared' },
};

/**
 * A row opening a List's screen: its List icon, its name and its count of open Items. Held,
 * right-clicked or from the keyboard, it opens the List menu (`useListMenu`), as the List screen's
 * «⋯» does.
 */
export function ListLinkRow({
  list,
  openCounts,
  state,
  subtitle,
  to,
  title,
  showVisibility = false,
}: ListLinkRowProps) {
  const { t } = useTranslation();
  const menu = useListMenu(list);
  const visibility = showVisibility ? VISIBILITY_BADGES[list.visibility] : undefined;
  return (
    <>
      <ListRow
        to={to ?? listPath(list.id)}
        state={state}
        title={title ?? list.name}
        subtitle={subtitle}
        spokenText={visibility === undefined ? undefined : t(visibility.spoken)}
        leading={<IconSquare {...listIcon(list)} badge={visibility?.badge} />}
        value={openCounts === undefined ? undefined : (openCounts.get(list.id) ?? 0)}
        menu={menu.items}
      />
      {menu.question}
    </>
  );
}
