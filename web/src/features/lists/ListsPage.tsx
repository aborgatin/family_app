import { type ReactNode, useState } from 'react';
import { useTranslation } from 'react-i18next';
import {
  Button,
  EmptyState,
  GroupedSection,
  IconSquare,
  ListRow,
  Page,
  Sections,
  SegmentedControl,
} from '@/shared/ui';
import { listIcon } from './listIcon';
import { readListsKind, storeListsKind } from './listsKindChoice';
import { listPath } from './listPaths';
import { KIND_TEXTS, LIST_KINDS, type List, type ListKind } from './listTypes';
import { isGoalList } from './useGoalLists';
import { useOpenItemCounts } from './useItems';
import { NewListSheet } from './NewListSheet';
import { newListId, useLists } from './useLists';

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
  /** The new List sheet being shown: its List id, made once when it opens (S3), and its kind. */
  const [adding, setAdding] = useState<{ id: string; kind: ListKind }>();

  // `useLists()` gives them by name.
  const lists =
    load.status === 'ready'
      ? load.value.filter(
          (list) =>
            list.kind === kind && (list.childId ?? undefined) === undefined && !isGoalList(list),
        )
      : [];
  const shared = lists.filter((list) => list.visibility === 'SHARED');
  const mine = lists.filter((list) => list.visibility === 'PRIVATE');

  function row(list: List) {
    return (
      <ListRow
        key={list.id}
        to={listPath(list.id)}
        title={list.name}
        leading={<IconSquare {...listIcon(list)} />}
        value={openCounts === undefined ? undefined : (openCounts.get(list.id) ?? 0)}
      />
    );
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
            setAdding({ id: newListId(), kind });
          }}
        />
      }
    >
      {adding !== undefined && (
        <NewListSheet
          key={adding.id}
          id={adding.id}
          save={save}
          kind={adding.kind}
          onClose={() => {
            setAdding(undefined);
          }}
        />
      )}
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
