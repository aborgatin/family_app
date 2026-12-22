import { useState, type ReactNode } from 'react';
import { useTranslation } from 'react-i18next';
import {
  EditableRow,
  GroupedSection,
  ListRow,
  SortableList,
  useEditableList,
  useFooterLines,
} from '@/shared/ui';
import { ENTRIES_MAX } from './recipeLimits';
import { newRecipeId } from './useRecipes';

interface EntriesSectionProps<T extends { id: string }> {
  /** Already translated: «Ингредиенты», and the accent row that adds one. */
  header: string;
  addLabel: string;
  /** In their order. */
  entries: readonly T[];
  /** Saves the whole list. */
  onSave: (entries: readonly T[]) => Promise<void>;
  /** How an entry reads in its row; `title` names it when it is moved or removed too. */
  rowOf: (entry: T) => { title: string; subtitle?: string; value?: string };
  /** Already translated: the question before removing it. */
  confirmRemove: (entry: T) => string;
  /**
   * The sheet that writes an entry: `entry`, or a new one with `id` when there is none; `onSave`
   * puts it in its place, or last.
   */
  sheet: (props: EntrySheetProps<T>) => ReactNode;
}

/** What the sheet of an Ingredient or a step is given. */
export interface EntrySheetProps<T> {
  /** The one being changed; none for a new one. */
  entry: T | undefined;
  /** The id to save it under. */
  id: string;
  onSave: (entry: T) => Promise<void>;
  onClose: () => void;
}

/**
 * The Ingredients or the steps on a Recipe's form: a tap on one, or on the accent row at the end,
 * opens its sheet; «Изменить» reorders (drag handle) and removes (⊖), a swipe or right-click
 * removes too, always after asking. Every change is saved at once, as the whole list.
 */
export function EntriesSection<T extends { id: string }>({
  header,
  addLabel,
  entries,
  onSave,
  rowOf,
  confirmRemove,
  sheet,
}: EntriesSectionProps<T>) {
  const { t } = useTranslation();
  const lines = useFooterLines();
  const list = useEditableList();
  // The id the open sheet writes to; a new one's is made once when the sheet opens (S3).
  const [openId, setOpenId] = useState<string>();
  const full = entries.length >= ENTRIES_MAX;

  function put(entry: T) {
    const known = entries.some(({ id }) => id === entry.id);
    return onSave(
      known ? entries.map((old) => (old.id === entry.id ? entry : old)) : [...entries, entry],
    );
  }

  function move(entry: T, to: number) {
    const others = entries.filter(({ id }) => id !== entry.id);
    return onSave([...others.slice(0, to), entry, ...others.slice(to)]);
  }

  return (
    <>
      <GroupedSection
        header={header}
        {...(entries.length > 0 && { edit: list.edit })}
        messages={[
          lines.failure(list.error),
          full && { text: t('recipes.entriesFull', { max: ENTRIES_MAX }) },
        ]}
        after={
          !full && (
            <ListRow
              accent
              title={addLabel}
              onClick={() => {
                setOpenId(newRecipeId());
              }}
            />
          )
        }
      >
        {entries.length > 0 && (
          <SortableList
            items={entries}
            itemId={(entry) => entry.id}
            itemTitle={(entry) => rowOf(entry).title}
            onMove={(entry, to) => list.attempt(() => move(entry, to))}
          >
            {(entry, sortable) => (
              <EditableRow
                {...rowOf(entry)}
                wrapTitle
                wrapSubtitle="words"
                sortable={sortable}
                busy={list.deleting === entry.id}
                onOpen={() => {
                  setOpenId(entry.id);
                }}
                confirm={{ title: confirmRemove(entry) }}
                onDelete={() => {
                  void list.remove(entry.id, entries.length === 1, () =>
                    onSave(entries.filter(({ id }) => id !== entry.id)),
                  );
                }}
              />
            )}
          </SortableList>
        )}
      </GroupedSection>
      {openId !== undefined &&
        sheet({
          entry: entries.find(({ id }) => id === openId),
          id: openId,
          onSave: put,
          onClose: () => {
            setOpenId(undefined);
          },
        })}
    </>
  );
}
