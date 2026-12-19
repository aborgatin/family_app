import { useState } from 'react';
import { useTranslation } from 'react-i18next';
import {
  failureMessages,
  fieldMessageKey,
  type ErrorMessage,
  type FieldMessages,
} from '@/shared/api';
import { GroupedSection, InputRow, Sheet, useFooterLines } from '@/shared/ui';

type Field = 'name' | 'anchor';
const FIELDS: readonly Field[] = ['name', 'anchor'];

interface NewLifeAreaSheetProps {
  /** The new Life area's id, made once when the sheet opened, so a retried save repeats it. */
  id: string;
  /** Adds it last; rejects when the save failed. */
  add: (id: string, name: string, anchor: string) => Promise<unknown>;
  /** Closes the sheet: after «Отмена», Esc, or once saved. */
  onClose: () => void;
}

/**
 * «Новая сфера»: «Название» (required) and «Подсказка» (the Anchor, optional), saved only with
 * «Готово».
 */
export function NewLifeAreaSheet({ id, add, onClose }: NewLifeAreaSheetProps) {
  const { t } = useTranslation();
  const lines = useFooterLines();
  const [name, setName] = useState('');
  const [anchor, setAnchor] = useState('');
  const [fieldErrors, setFieldErrors] = useState<FieldMessages<Field>>({});
  const [formError, setFormError] = useState<ErrorMessage>();
  const [saving, setSaving] = useState(false);

  async function done() {
    setFormError(undefined);
    const trimmed = name.trim();
    if (trimmed === '') {
      setFieldErrors({ name: fieldMessageKey('required') });
      return;
    }
    setFieldErrors({});
    setSaving(true);
    try {
      await add(id, trimmed, anchor);
      onClose();
    } catch (error: unknown) {
      const { fieldMessages, formMessage } = failureMessages(error, FIELDS);
      setFieldErrors(fieldMessages);
      setFormError(formMessage);
      setSaving(false);
    }
  }

  return (
    <Sheet
      open
      onOpenChange={(open) => {
        if (!open) onClose();
      }}
      title={t('goals.areas.newTitle')}
      onDone={() => void done()}
      busy={saving}
    >
      <GroupedSection messages={lines.form({ fields: FIELDS, fieldErrors, formError })}>
        <InputRow
          label={t('goals.areas.name')}
          name="name"
          autoComplete="off"
          value={name}
          onChange={setName}
        />
        <InputRow
          label={t('goals.areas.anchor')}
          name="anchor"
          autoComplete="off"
          placeholder={t('goals.areas.anchorExample')}
          value={anchor}
          onChange={setAnchor}
        />
      </GroupedSection>
    </Sheet>
  );
}
