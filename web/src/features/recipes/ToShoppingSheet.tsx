import { useState } from 'react';
import { useTranslation } from 'react-i18next';
import {
  CheckRow,
  EmptyState,
  GroupedSection,
  Icon,
  ListRow,
  LoadingRow,
  Sections,
  SelectRow,
  Sheet,
} from '@/shared/ui';
import type { Recipe } from './useRecipes';
import { useToShopping, type AddedToShopping, type SheetIngredient } from './useToShopping';

interface ToShoppingSheetProps {
  recipe: Recipe;
  /** After the Ingredients are on the List: at once, offline too; not when none went there. */
  onAdded: (added: AddedToShopping) => void;
  /** Closes the sheet: after «Отмена», Esc, or once done. */
  onClose: () => void;
}

/**
 * «В покупки» (ticket #255): the Shopping list (asked for the first time), then the Recipe's names only, no amounts: «Купить»,
 * ticked, and «Обычно есть дома», collapsed and unticked. A name already open on the List says so
 * instead of having a tick. «Добавить» remembers which group each name was left in; with nothing to
 * add it is «Готово», and only remembers.
 */
export function ToShoppingSheet({ recipe, onAdded, onClose }: ToShoppingSheetProps) {
  const { t } = useTranslation();
  const shopping = useToShopping(recipe);
  const [showAtHome, setShowAtHome] = useState(false);
  const [busy, setBusy] = useState(false);

  async function finish() {
    setBusy(true);
    try {
      const added = await shopping?.finish();
      if (added !== undefined) onAdded(added);
      onClose();
    } finally {
      setBusy(false);
    }
  }

  function row(ingredient: SheetIngredient) {
    return ingredient.open ? (
      <ListRow
        key={ingredient.key}
        leading={<Icon name="check" size={18} secondary />}
        title={ingredient.name}
        wrapTitle
        muted
        value={t('recipes.shopping.alreadyThere')}
      />
    ) : (
      <CheckRow
        key={ingredient.key}
        label={ingredient.name}
        checked={ingredient.ticked}
        onChange={(ticked) => shopping?.tick(ingredient, ticked)}
      />
    );
  }

  function content() {
    if (shopping === undefined) {
      return (
        <GroupedSection>
          <LoadingRow />
        </GroupedSection>
      );
    }
    const { lists, list, chooseList, ingredients } = shopping;
    if (lists.length === 0) return <EmptyState>{t('recipes.shopping.noList')}</EmptyState>;
    const toBuy = ingredients.filter(({ atHome }) => !atHome);
    const atHome = ingredients.filter((ingredient) => ingredient.atHome);
    return (
      <Sections>
        <GroupedSection
          messages={list === undefined ? [{ text: t('recipes.shopping.chooseList') }] : []}
        >
          <SelectRow
            label={t('recipes.shopping.list')}
            name="list"
            options={[
              ...(list === undefined
                ? [{ value: '', label: t('recipes.shopping.noneChosen') }]
                : []),
              ...lists.map(({ id, name }) => ({ value: id, label: name })),
            ]}
            value={list?.id ?? ''}
            onChange={chooseList}
          />
        </GroupedSection>
        <GroupedSection
          header={t('recipes.shopping.toBuy')}
          messages={[
            {
              text: t(
                toBuy.length === 0
                  ? 'recipes.shopping.nothingToBuy'
                  : 'recipes.shopping.toBuyAbout',
              ),
            },
          ]}
        >
          {toBuy.map(row)}
        </GroupedSection>
        {atHome.length > 0 && (
          <GroupedSection
            header={t('recipes.shopping.atHome')}
            action={{
              label: t(showAtHome ? 'recipes.shopping.hide' : 'recipes.shopping.show'),
              onClick: () => {
                setShowAtHome(!showAtHome);
              },
              expanded: showAtHome,
            }}
          >
            {showAtHome && atHome.map(row)}
          </GroupedSection>
        )}
      </Sections>
    );
  }

  return (
    <Sheet
      open
      onOpenChange={(open) => {
        if (!open) onClose();
      }}
      title={t('recipes.shopping.title')}
      doneLabel={shopping?.does === 'remember' ? t('ui.done') : t('recipes.shopping.add')}
      doneDisabled={shopping?.does === undefined}
      busy={busy}
      onDone={() => void finish()}
    >
      {content()}
    </Sheet>
  );
}
