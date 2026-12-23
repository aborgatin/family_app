import { useState } from 'react';
import { useTranslation } from 'react-i18next';
import { failureMessages, throwIfTooLong, type FieldMessages } from '@/shared/api';
import { GroupedSection, Sheet, TextAreaRow, useFooterLines } from '@/shared/ui';
import type { EntrySheetProps } from './EntriesSection';
import { STEP_MAX } from './recipeLimits';
import type { RecipeStep } from './useRecipes';

const FIELDS = ['text'] as const;

/** «Новый шаг», or one of the Recipe's: its text, required. */
export function StepSheet({ entry, id, onSave, onClose }: EntrySheetProps<RecipeStep>) {
  const { t } = useTranslation();
  const lines = useFooterLines();
  const [text, setText] = useState(entry?.text ?? '');
  const [fieldErrors, setFieldErrors] = useState<FieldMessages<'text'>>({});

  async function done() {
    const saved = text.trim();
    try {
      throwIfTooLong('text', saved, STEP_MAX);
      await onSave({ id, text: saved });
    } catch (error: unknown) {
      setFieldErrors(failureMessages(error, FIELDS).fieldMessages);
      return;
    }
    onClose();
  }

  return (
    <Sheet
      open
      onOpenChange={(open) => {
        if (!open) onClose();
      }}
      title={t(entry === undefined ? 'recipes.newStep' : 'recipes.editStep')}
      doneDisabled={text.trim() === ''}
      onDone={() => void done()}
    >
      <GroupedSection messages={lines.form({ fields: FIELDS, fieldErrors })}>
        <TextAreaRow label={t('recipes.stepText')} name="text" value={text} onChange={setText} />
      </GroupedSection>
    </Sheet>
  );
}
