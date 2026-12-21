import { type ReactNode, useState } from 'react';
import { useTranslation } from 'react-i18next';
import { Button, EmptyState, GroupedSection, Page, Sections, SegmentedControl } from '@/shared/ui';
import { ListLinkRow } from './ListLinkRow';
import { readListsKind, storeListsKind } from './listsKindChoice';
import { KIND_TEXTS, LIST_KINDS, type List, type ListKind } from './listTypes';
import { byVisibility, isFamilyList } from './listGroups';
import { useOpenItemCounts } from './useItems';
import { useNewListSheet } from './NewListSheet';
import { useLists } from './useLists';

interface ListsPageProps {
  /** The app's tab bar. */
  tabBar: ReactNode;
}

/**
 * «Списки» (`/lists`), the second tab: the Lists of one List kind, chosen with the segments
 * «Покупки» / «TODO» / «Желания» (kept on the device, `listsKindChoice`; «Покупки» the first
 * time). Shared lists first in a group with no header, then the
 * Member's Private ones under «Только мои» (left out when there are none), each by name, every
 * row with its List icon and its count of open Items. Child lists and Goal lists live on their
 * Child page and Goal page and are left out. «+» in the nav bar opens the new List sheet
 * for the chosen kind, named by its «Новый список …» title. Data only through `useLists()`.
 */
export function ListsPage({ tabBar }: ListsPageProps) {
  const { t } = useTranslation();
  const { load, save } = useLists();
  const openCounts = useOpenItemCounts();
  const [kind, setKind] = useState<ListKind>(readListsKind);
  const newList = useNewListSheet(save);

  // `useLists()` gives them by name.
  const lists =
    load.status === 'ready'
      ? load.value.filter((list) => list.kind === kind && isFamilyList(list))
      : [];
  const { shared, mine } = byVisibility(lists);

  function row(list: List) {
    return <ListLinkRow key={list.id} list={list} openCounts={openCounts} />;
  }

  return (
    <Page
      title={t('lists.title')}
      tabBar={tabBar}
      actions={
        <Button
          icon="add"
          label={t(KIND_TEXTS[kind].newTitle)}
          onClick={() => {
            newList.open(kind);
          }}
        />
      }
    >
      {newList.sheet}
      <Sections>
        <GroupedSection>
          <SegmentedControl
            label={t('lists.kind.label')}
            labelHidden
            name="kind"
            options={LIST_KINDS.map((value) => ({ value, label: t(KIND_TEXTS[value].choice) }))}
            value={kind}
            onChange={(chosen) => {
              setKind(chosen);
              storeListsKind(chosen);
            }}
          />
        </GroupedSection>
        {load.status === 'loading' ? (
          <EmptyState role="status">{t('common.loading')}</EmptyState>
        ) : lists.length === 0 ? (
          <EmptyState>{t('lists.empty')}</EmptyState>
        ) : (
          <>
            {shared.length > 0 && <GroupedSection>{shared.map(row)}</GroupedSection>}
            {mine.length > 0 && (
              <GroupedSection header={t('lists.onlyMine')}>{mine.map(row)}</GroupedSection>
            )}
          </>
        )}
      </Sections>
    </Page>
  );
}
