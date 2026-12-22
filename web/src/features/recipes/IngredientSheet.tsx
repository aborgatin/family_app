import { useState } from 'react';
import { useTranslation } from 'react-i18next';
import { failureMessages, type FieldMessages } from '@/shared/api';
import { GroupedSection, InputRow, Sheet, useFooterLines } from '@/shared/ui';
import type { EntrySheetProps } from './EntriesSection';
import { ingredientDraft, ingredientOf, type IngredientDraft } from './recipeLimits';
import type { Ingredient } from './useRecipes';

type Field = keyof IngredientDraft;

const FIELDS: readonly Field[] = ['name', 'amount', 'unit', 'remark'];

/** «Новый ингредиент», or one of the Recipe's: only «Название» is needed. */
export function IngredientSheet({ entry, id, onSave, onClose }: EntrySheetProps<Ingredient>) {
  const { t } = useTranslation();
  const lines = useFooterLines();
  // What it was when the sheet opened, so an amount shown rounded and left alone stays as it is.
  const [before] = useState(entry);
  const [draft, setDraft] = useState(() => ingredientDraft(entry));
  const [fieldErrors, setFieldErrors] = useState<FieldMessages<Field>>({});
  const field = (name: Field) => ({
    name,
    autoComplete: 'off',
    value: draft[name],
    onChange: (value: string) => {
      setDraft((old) => ({ ...old, [name]: value }));
    },
  });

  async function done() {
    try {
      await onSave({ id, ...ingredientOf(draft, before) });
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
      title={t(before === undefined ? 'recipes.newIngredient' : 'recipes.editIngredient')}
      doneDisabled={draft.name.trim() === ''}
      onDone={() => void done()}
    >
      <GroupedSection messages={lines.form({ fields: FIELDS, fieldErrors })}>
        <InputRow label={t('recipes.name')} {...field('name')} />
        <InputRow label={t('recipes.amount')} inputMode="decimal" {...field('amount')} />
        <InputRow
          label={t('recipes.unit')}
          placeholder={t('recipes.unitExample')}
          {...field('unit')}
        />
        <InputRow
          label={t('recipes.remark')}
          placeholder={t('recipes.remarkExample')}
          {...field('remark')}
        />
      </GroupedSection>
    </Sheet>
  );
}
