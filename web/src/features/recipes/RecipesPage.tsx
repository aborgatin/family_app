import { useState } from 'react';
import { useTranslation } from 'react-i18next';
import {
  Button,
  EmptyState,
  FilterChips,
  GroupedSection,
  ListRow,
  Page,
  PictureCard,
  PictureGrid,
  RowPicture,
  SearchField,
  Sections,
  SegmentedControl,
  TabContent,
} from '@/shared/ui';
import { NewRecipeSheet } from './NewRecipeSheet';
import { RecipeCover } from './RecipeCover';
import { recipePath } from './recipesPaths';
import { fits, NO_SEARCH } from './recipeSearch';
import { readRecipesTab, storeRecipesTab, type RecipesTab } from './recipesTab';
import { minutesText } from './recipeTexts';
import { isOnlyLink, newId, useRecipes, type Recipe } from './useRecipes';

interface RecipesPageProps {
  /** Path of Home, where the screen goes back to. */
  homePath: string;
}

/**
 * The Recipes «Рецепты» (`/recipes`), back to Home, in two tabs kept on the device (`recipesTab`):
 * «Сохранённые», a dense list with small pictures, newest first, those that are only a link last under «Не разобраны»;
 * and «Избранные», a grid of large pictures. «+» in the nav bar opens «Новый рецепт», which lands
 * in «Сохранённые», so the screen goes there, with nothing left narrowing it. A search field and the
 * filters «До 30 мин» and «Заготовка» narrow both tabs; a tab with no Recipes has neither.
 */
export function RecipesPage({ homePath }: RecipesPageProps) {
  const { t } = useTranslation();
  const { load, add } = useRecipes();
  const [tab, setTab] = useState<RecipesTab>(readRecipesTab);
  const [search, setSearch] = useState(NO_SEARCH);
  // The id of the Recipe being added, made once when the sheet opens (S3).
  const [addingId, setAddingId] = useState<string>();

  const open = (chosen: RecipesTab) => {
    setTab(chosen);
    storeRecipesTab(chosen);
  };
  const startAdding = () => {
    setAddingId(newId());
  };
  const inTab =
    load.status === 'ready'
      ? load.value.filter((recipe) => recipe.favourite === (tab === 'favourites'))
      : [];
  const found = inTab.filter((recipe) => fits(recipe, search));

  return (
    <Page
      title={t('recipes.title')}
      back={{ to: homePath, title: t('app.name') }}
      actions={<Button icon="add" label={t('recipes.newTitle')} onClick={startAdding} />}
    >
      {addingId !== undefined && (
        <NewRecipeSheet
          key={addingId}
          id={addingId}
          add={add}
          onAdded={() => {
            open('saved');
            setSearch(NO_SEARCH);
          }}
          onClose={() => {
            setAddingId(undefined);
          }}
        />
      )}
      <Sections>
        <GroupedSection>
          <SegmentedControl
            label={t('recipes.tabs')}
            labelHidden
            tabs
            name="tab"
            options={[
              { value: 'saved', label: t('recipes.saved') },
              { value: 'favourites', label: t('recipes.favourites') },
            ]}
            value={tab}
            onChange={open}
          />
        </GroupedSection>
        {inTab.length > 0 && (
          <SearchField
            label={t('recipes.search')}
            value={search.text}
            onChange={(text) => {
              setSearch({ ...search, text });
            }}
            filters={
              <FilterChips
                label={t('recipes.filters')}
                filters={[
                  {
                    label: t('recipes.quick'),
                    on: search.quick,
                    onChange: (quick) => {
                      setSearch({ ...search, quick });
                    },
                  },
                  {
                    label: t('recipes.makeAhead'),
                    on: search.makeAhead,
                    onChange: (makeAhead) => {
                      setSearch({ ...search, makeAhead });
                    },
                  },
                ]}
              />
            }
          />
        )}
        <TabContent>
          {load.status === 'loading' ? (
            <EmptyState role="status">{t('common.loading')}</EmptyState>
          ) : inTab.length === 0 ? (
            <EmptyTab tab={tab} onAdd={startAdding} />
          ) : found.length === 0 ? (
            <EmptyState icon="search" role="status">
              {t('recipes.nothingFound')}
            </EmptyState>
          ) : tab === 'saved' ? (
            <SavedRecipes recipes={found} />
          ) : (
            <PictureGrid label={t('recipes.favourites')}>
              {found.map((recipe) => (
                <PictureCard
                  key={recipe.id}
                  to={recipePath(recipe.id)}
                  title={recipe.name}
                  subtitle={minutesText(t, recipe)}
                  picture={<RecipeCover recipe={recipe} />}
                />
              ))}
            </PictureGrid>
          )}
        </TabContent>
      </Sections>
    </Page>
  );
}

/** What a tab with no Recipes says; «Сохранённые» offers to add one. */
function EmptyTab({ tab, onAdd }: { tab: RecipesTab; onAdd: () => void }) {
  const { t } = useTranslation();
  if (tab === 'favourites') {
    return <EmptyState icon="heart">{t('recipes.emptyFavourites')}</EmptyState>;
  }
  return (
    <EmptyState icon="chefHat" action={<Button onClick={onAdd}>{t('recipes.add')}</Button>}>
      {t('recipes.emptySaved')}
    </EmptyState>
  );
}

/** «Сохранённые» in their order, then those that are only a link, under «Не разобраны». */
function SavedRecipes({ recipes }: { recipes: readonly Recipe[] }) {
  const { t } = useTranslation();
  const rows = (some: readonly Recipe[]) =>
    some.map((recipe) => (
      <ListRow
        key={recipe.id}
        to={recipePath(recipe.id)}
        title={recipe.name}
        leading={<RowPicture picture={<RecipeCover recipe={recipe} />} />}
        value={minutesText(t, recipe)}
      />
    ));
  const onlyLinks = recipes.filter(isOnlyLink);
  const others = recipes.filter((recipe) => !isOnlyLink(recipe));
  return (
    <>
      {others.length > 0 && (
        <GroupedSection label={t('recipes.saved')}>{rows(others)}</GroupedSection>
      )}
      {onlyLinks.length > 0 && (
        <GroupedSection header={t('recipes.onlyLinks')}>{rows(onlyLinks)}</GroupedSection>
      )}
    </>
  );
}
