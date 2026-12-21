import { useCallback, useState } from 'react';
import { useTranslation } from 'react-i18next';
import {
  EditableRow,
  EditButton,
  GroupedSection,
  ListRow,
  LoadingRow,
  Page,
  useAutoSaveText,
  useEditableList,
  useFooterLines,
  useReportFailure,
  useRowFailures,
  type ReportFailure,
} from '@/shared/ui';
import type { Medicine } from './medicalTypes';
import { NewMedicineSheet } from './NewMedicineSheet';
import { newMedicineId, useMedicines } from './useMedicines';

interface MedicinesPageProps {
  /** Path of Settings, where the screen goes back to. */
  settingsPath: string;
}

/**
 * Settings «Лекарства», built like «Поля профиля»: a row per Medicine, by name, renamed in place
 * (auto-saved; a name the list already has is refused); «Изменить» in the nav bar, a swipe or
 * right-click deletes, always after the action sheet. «Добавить лекарство» opens the «Новое
 * лекарство» sheet. All data access goes through `useMedicines()`.
 */
export function MedicinesPage({ settingsPath }: MedicinesPageProps) {
  const { t } = useTranslation();
  const lines = useFooterLines();
  const { load, add, rename, remove } = useMedicines();
  const list = useEditableList();
  const failures = useRowFailures();
  // Made once when the sheet opens, so a retried save repeats the same idempotent upsert (S3).
  const [addingId, setAddingId] = useState<string>();

  const medicines = load.status === 'ready' ? load.value : [];

  return (
    <Page
      title={t('medicines.title')}
      back={{ to: settingsPath, title: t('settings.title') }}
      {...(medicines.length > 0 && { actions: <EditButton {...list.edit} /> })}
    >
      {addingId !== undefined && (
        <NewMedicineSheet
          key={addingId}
          id={addingId}
          add={add}
          onClose={() => {
            setAddingId(undefined);
          }}
        />
      )}
      <GroupedSection
        label={t('medicines.title')}
        {...(medicines.length > 0 && { edit: { ...list.edit, inNavBar: true } })}
        messages={[
          ...failures.messages,
          lines.failure(list.error),
          load.status === 'ready' && medicines.length === 0 && { text: t('medicines.empty') },
        ]}
        after={
          load.status === 'loading' ? (
            <LoadingRow />
          ) : (
            <ListRow
              accent
              title={t('medicines.add')}
              onClick={() => {
                setAddingId(newMedicineId());
              }}
            />
          )
        }
      >
        {medicines.map((medicine) => (
          <MedicineRow
            key={medicine.id}
            medicine={medicine}
            rename={rename}
            onFailure={failures.report}
            busy={list.deleting === medicine.id}
            onDelete={() => {
              void list.remove(medicine.id, medicines.length === 1, () => remove(medicine));
            }}
          />
        ))}
      </GroupedSection>
    </Page>
  );
}

interface MedicineRowProps {
  medicine: Medicine;
  rename: (medicine: Medicine, name: string) => Promise<Medicine>;
  /** Tells the section about this row's failed save (or that it cleared), for its footer. */
  onFailure: ReportFailure;
  busy: boolean;
  onDelete: () => void;
}

function MedicineRow({ medicine, rename, onFailure, busy, onDelete }: MedicineRowProps) {
  const { t } = useTranslation();
  const save = useCallback(
    async (name: string) => (await rename(medicine, name.trim())).name,
    [medicine, rename],
  );
  const name = useAutoSaveText({ name: medicine.id, saved: medicine.name, save, required: true });

  useReportFailure(onFailure, medicine.id, name.failure);

  return (
    <EditableRow
      title={medicine.name}
      busy={busy}
      input={{ ...name.input, label: t('medicines.nameOf', { name: medicine.name }) }}
      confirm={{ title: t('medicines.confirmDelete', { name: medicine.name }) }}
      onDelete={onDelete}
    />
  );
}
