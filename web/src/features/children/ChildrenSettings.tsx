import { useState, type ReactNode } from 'react';
import { useTranslation } from 'react-i18next';

import { ChildAvatarOf } from './ChildAvatarOf';
import {
  EditableRow,
  GroupedSection,
  LoadingRow,
  useEditableList,
  useFooterLines,
  type NavMenuItem,
} from '@/shared/ui';
import { childSettingsPath } from './ChildSettingsPage';
import { useAge } from './age';
import { NewChildSheet } from './NewChildSheet';
import { newChildId, useChildren } from './useChildren';

/**
 * «Добавить ребёнка» for the «+» menu of Settings «Взрослые и дети», and the «Новый ребёнок» sheet
 * it opens (render `sheet`). The id of the Child being added is made once when the sheet opens, so
 * a retried save repeats the same idempotent PUT instead of creating a second Child (S3).
 */
export function useAddChild(): { item: NavMenuItem; sheet: ReactNode } {
  const { t } = useTranslation();
  const { save } = useChildren();
  const [addingId, setAddingId] = useState<string>();
  return {
    item: {
      label: t('children.add'),
      onSelect: () => {
        setAddingId(newChildId());
      },
    },
    sheet: addingId !== undefined && (
      <NewChildSheet
        key={addingId}
        id={addingId}
        save={save}
        onClose={() => {
          setAddingId(undefined);
        }}
      />
    ),
  };
}

/**
 * «Дети» in Settings: a row per Child (colour, name, age, chevron) opening the Child's screen;
 * «Детей пока нет» with none (adding is in the screen's «+» menu, `useAddChild`). Edit mode, a swipe or right-click delete,
 * always after the action sheet; Children have no order to change. All data access goes through
 * `useChildren()`, so M2 can move it onto the local store + Outbox without touching this component.
 */
export function ChildrenSettings() {
  const { t } = useTranslation();
  const lines = useFooterLines();
  const { load, remove } = useChildren();
  const age = useAge();
  const list = useEditableList();

  const children = load.status === 'ready' ? load.value : [];

  return (
    <GroupedSection
      header={t('settings.children')}
      {...(children.length > 0 && { edit: list.edit })}
      messages={[
        lines.failure(list.error),
        load.status === 'ready' && children.length === 0 && { text: t('children.empty') },
      ]}
      after={load.status === 'loading' && <LoadingRow />}
    >
      {children.map((child) => (
        <EditableRow
          key={child.id}
          to={childSettingsPath(child.id)}
          leading={
            <ChildAvatarOf name={child.name} color={child.color} avatar={child.avatar} size="row" />
          }
          title={child.name}
          value={child.birthday === null ? undefined : age(child.birthday)}
          busy={list.deleting === child.id}
          confirm={{
            title: t('children.confirmDelete', { name: child.name }),
            message: t('children.deleteTakesAll'),
          }}
          onDelete={() => {
            void list.remove(child.id, children.length === 1, () => remove(child.id));
          }}
        />
      ))}
    </GroupedSection>
  );
}
