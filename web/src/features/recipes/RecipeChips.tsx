import { useMemo, useState } from 'react';
import { useTranslation } from 'react-i18next';
import { useRecipesOnList, type TakenBack } from '@/features/lists';
import { RemovableChips, Toast } from '@/shared/ui';
import { useRecipes } from './useRecipes';

/**
 * «Из рецептов» above a Shopping list (ticket #256): a chip per Recipe with an open Item there. Its
 * × takes back what is there only for that Recipe, with «Отменить» until the message is closed or
 * the next ×. A deleted Recipe has no chip. Nothing without chips.
 */
export function RecipeChips({ listId }: { listId: string }) {
  const { t } = useTranslation();
  const { load } = useRecipes();
  const savedIds = useMemo(
    () => (load.status === 'ready' ? load.value.map(({ id }) => id) : []),
    [load],
  );
  const onList = useRecipesOnList(listId, savedIds);
  const [removed, setRemoved] = useState<{ name: string; taken: TakenBack }>();
  if (load.status === 'loading' || onList === undefined) return null;

  const recipes = load.value
    .filter(({ id }) => onList.recipeIds.has(id))
    .sort((a, b) => a.name.localeCompare(b.name, 'ru'));

  function message() {
    if (removed === undefined) return undefined;
    const count = removed.taken.items.length;
    return count === 0
      ? t('recipes.chips.allStay', { name: removed.name })
      : t('recipes.chips.removed', { count });
  }

  return (
    <>
      {recipes.length > 0 && (
        <RemovableChips
          header={t('recipes.chips.title')}
          chips={recipes.map(({ id, name }) => ({
            id,
            label: name,
            removeLabel: t('recipes.chips.remove', { name }),
            onRemove: () => {
              void onList.takeBack(id).then((taken) => {
                setRemoved({ name, taken });
              });
            },
          }))}
        />
      )}
      <Toast
        tone="info"
        message={message()}
        action={{
          label: t('recipes.chips.undo'),
          onClick: () => {
            if (removed !== undefined) void onList.restore(removed.taken);
            setRemoved(undefined);
          },
        }}
        onClose={() => {
          setRemoved(undefined);
        }}
      />
    </>
  );
}
