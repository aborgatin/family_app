import { useState } from 'react';
import { useTranslation } from 'react-i18next';
import {
  Button,
  EmptyState,
  GroupedSection,
  Page,
  Sections,
  SegmentedControl,
  TabContent,
} from '@/shared/ui';
import { ListLinkRow } from './ListLinkRow';
import { readListsKind, storeListsKind } from './listsKindChoice';
import { KIND_TEXTS, LIST_KINDS, type ListKind } from './listTypes';
import { isFamilyList } from './listGroups';
import { useOpenItemCounts } from './useItems';
import { useNewListSheet } from './NewListSheet';
import { useLists } from './useLists';

interface ListsPageProps {
  /** Path of Home, where its back button goes. */
  homePath: string;
}

/**
 * «Списки» (`/lists`), a Module, back to Home: the Lists of one List kind, chosen with the segments
 * «Покупки» / «TODO» / «Желания» (kept on the device, `listsKindChoice`; «Покупки» the first
 * time). One group by name, Shared and Private lists together, every row with its List icon
 * carrying its Visibility badge (a lock or two people) and its count of open Items. Child lists
 * and Goal lists live on their Child page and Goal page and are left out. «+» in the nav bar opens
 * the new List sheet for the chosen kind, named by its «Новый список …» title. Data only through
 * `useLists()`.
 */
export function ListsPage({ homePath }: ListsPageProps) {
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

  return (
    <Page
      title={t('lists.title')}
      back={{ to: homePath, title: t('app.name') }}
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
            tabs
            name="kind"
            options={LIST_KINDS.map((value) => ({ value, label: t(KIND_TEXTS[value].choice) }))}
            value={kind}
            onChange={(chosen) => {
              setKind(chosen);
              storeListsKind(chosen);
            }}
          />
        </GroupedSection>
        <TabContent>
          {load.status === 'loading' ? (
            <EmptyState role="status">{t('common.loading')}</EmptyState>
          ) : lists.length === 0 ? (
            <EmptyState>{t('lists.empty')}</EmptyState>
          ) : (
            <GroupedSection>
              {lists.map((list) => (
                <ListLinkRow key={list.id} list={list} openCounts={openCounts} showVisibility />
              ))}
            </GroupedSection>
          )}
        </TabContent>
      </Sections>
    </Page>
  );
}
