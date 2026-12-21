import { useState } from 'react';
import { useTranslation } from 'react-i18next';
import { GroupedSection, ListRow, LoadingRow } from '@/shared/ui';
import { ListLinkRow } from './ListLinkRow';
import { KIND_TEXTS } from './listTypes';
import { NewListSheet } from './NewListSheet';
import { useOpenItemCounts } from './useItems';
import { newListId, useLists } from './useLists';

interface ListsSectionProps {
  /** The Child whose Child lists to show, on their Child page. */
  childId: string;
}

/**
 * «Списки» on a Child page: a row (`ListLinkRow`) per Child list by name, with its List icon, the
 * kind as subtitle and its count of open Items; «Добавить список» opens «Новый список» for a Child
 * list. All data access goes through `useLists()`. (Home shows the pinned Lists instead,
 * `PinnedSection`, and every List is on «Списки», `ListsPage`.)
 */
export function ListsSection({ childId }: ListsSectionProps) {
  const { t } = useTranslation();
  const { load, save } = useLists();
  const openCounts = useOpenItemCounts();
  // The «Новый список» sheet being shown: its List id, made once when it opens (S3).
  const [adding, setAdding] = useState<string>();

  const loading = load.status === 'loading';
  const lists =
    load.status === 'ready' ? load.value.filter((list) => list.childId === childId) : [];

  return (
    <>
      {adding !== undefined && (
        <NewListSheet
          key={adding}
          id={adding}
          save={save}
          childId={childId}
          onClose={() => {
            setAdding(undefined);
          }}
        />
      )}
      <GroupedSection
        header={t('lists.title')}
        messages={[!loading && lists.length === 0 && { text: t('lists.empty') }]}
        after={
          loading ? (
            <LoadingRow />
          ) : (
            <ListRow
              accent
              title={t('lists.add')}
              onClick={() => {
                setAdding(newListId());
              }}
            />
          )
        }
      >
        {lists.map((list) => (
          <ListLinkRow
            key={list.id}
            list={list}
            openCounts={openCounts}
            subtitle={t(KIND_TEXTS[list.kind].name)}
          />
        ))}
      </GroupedSection>
    </>
  );
}
