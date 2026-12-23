import { useState } from 'react';
import { useTranslation } from 'react-i18next';
import { failureMessages, type FieldMessages } from '@/shared/api';
import { GroupedSection, InputRow, Sheet, useFooterLines } from '@/shared/ui';
import type { useRecipes } from './useRecipes';

type Field = 'name' | 'source';

const FIELDS: readonly Field[] = ['name', 'source'];

interface NewRecipeSheetProps {
  /** The new Recipe's id, made once when the sheet opened (S3). */
  id: string;
  add: ReturnType<typeof useRecipes>['add'];
  /** After it is saved: at once, offline too. */
  onAdded: () => void;
  /** Closes the sheet: after «Отмена», Esc, or once saved. */
  onClose: () => void;
}

/**
 * «Новый рецепт»: «Название» («Готово» waits for it) and «Источник», so a link found somewhere is
 * saved in a moment. The rest is filled in later, on the Recipe's form.
 */
export function NewRecipeSheet({ id, add, onAdded, onClose }: NewRecipeSheetProps) {
  const { t } = useTranslation();
  const lines = useFooterLines();
  const [name, setName] = useState('');
  const [source, setSource] = useState('');
  const [fieldErrors, setFieldErrors] = useState<FieldMessages<Field>>({});

  async function done() {
    try {
      await add(id, name, source);
    } catch (error: unknown) {
      setFieldErrors(failureMessages(error, FIELDS).fieldMessages);
      return;
    }
    onAdded();
    onClose();
  }

  return (
    <Sheet
      open
      onOpenChange={(open) => {
        if (!open) onClose();
      }}
      title={t('recipes.newTitle')}
      doneDisabled={name.trim() === ''}
      onDone={() => void done()}
    >
      <GroupedSection
        messages={[...lines.form({ fields: FIELDS, fieldErrors }), { text: t('recipes.newAbout') }]}
      >
        <InputRow
          label={t('recipes.name')}
          name="name"
          autoComplete="off"
          value={name}
          onChange={setName}
        />
        <InputRow
          label={t('recipes.source')}
          name="source"
          autoComplete="off"
          placeholder={t('recipes.sourceExample')}
          value={source}
          onChange={setSource}
        />
      </GroupedSection>
    </Sheet>
  );
}
