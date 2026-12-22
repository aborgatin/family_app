import { useCallback } from 'react';
import { useTranslation } from 'react-i18next';
import { useNavigate, useParams } from 'react-router';
import { formatNumber } from '@/shared/numbers';
import {
  autoSaveMessages,
  ConfirmRow,
  GroupedSection,
  InputRow,
  Page,
  Sections,
  SwitchRow,
  TextAreaRow,
  useAutoSaveChoice,
  useAutoSaveText,
} from '@/shared/ui';
import { amountFor } from './amounts';
import { CoverSection } from './CoverSection';
import { EntriesSection } from './EntriesSection';
import { IngredientSheet } from './IngredientSheet';
import { NoRecipe } from './NoRecipe';
import type { NumberField, TEXT_MAX } from './recipeLimits';
import { RECIPES_PATH, recipePath } from './recipesPaths';
import { StepSheet } from './StepSheet';
import { useRecipe, type Recipe, type useRecipes } from './useRecipes';

type Recipes = ReturnType<typeof useRecipes>;

/**
 * A Recipe's form (`/recipes/:recipeId/edit`), back to its screen: every field saves itself, all
 * but «Название» may stay empty. The cover comes first (`CoverSection`). Its Ingredients and steps are changed one by one (`EntriesSection`).
 * «Удалить рецепт» at the end asks first. An unknown Recipe says so.
 */
export function RecipeEditPage() {
  const { t } = useTranslation();
  const { recipeId } = useParams();
  const { recipe, ...recipes } = useRecipe(recipeId);
  const navigate = useNavigate();
  if (recipe === undefined) return <NoRecipe loading={recipes.load.status === 'loading'} />;

  return (
    <Page
      title={t('recipes.editTitle')}
      back={{ to: recipePath(recipe.id), title: t('recipes.pageTitle') }}
    >
      <Sections key={recipe.id}>
        <CoverSection recipe={recipe} recipes={recipes} />
        <MainFields recipe={recipe} recipes={recipes} />
        <EntriesSection
          header={t('recipes.ingredients')}
          addLabel={t('recipes.addIngredient')}
          entries={recipe.ingredients}
          onSave={(ingredients) => recipes.setIngredients(recipe, ingredients)}
          rowOf={(ingredient) => {
            const amount = amountFor(ingredient, undefined);
            return {
              title: ingredient.name,
              ...(ingredient.remark !== null && { subtitle: ingredient.remark }),
              ...(amount !== undefined && { value: amount }),
            };
          }}
          confirmRemove={({ name }) => t('recipes.removeIngredient', { name })}
          sheet={(props) => <IngredientSheet key={props.id} {...props} />}
        />
        <EntriesSection
          header={t('recipes.steps')}
          addLabel={t('recipes.addStep')}
          entries={recipe.steps}
          onSave={(steps) => recipes.setSteps(recipe, steps)}
          rowOf={({ text }) => ({ title: text })}
          confirmRemove={() => t('recipes.removeStep')}
          sheet={(props) => <StepSheet key={props.id} {...props} />}
        />
        <MoreFields recipe={recipe} recipes={recipes} />
        <GroupedSection>
          <ConfirmRow
            title={t('recipes.delete')}
            confirm={{
              title: t('recipes.confirmDelete', { name: recipe.name }),
              action: t('ui.delete'),
            }}
            onConfirm={() => {
              // Leave first: the Recipe is gone from the local store as soon as it is deleted.
              void navigate(RECIPES_PATH, { replace: true });
              void recipes.remove(recipe);
            }}
          />
        </GroupedSection>
      </Sections>
    </Page>
  );
}

interface FieldsProps {
  recipe: Recipe;
  recipes: Recipes;
}

/** «Название», «Минуты», «Порции» and «Заготовка». */
function MainFields({ recipe, recipes }: FieldsProps) {
  const { t } = useTranslation();
  const { setMakeAhead } = recipes;
  const name = useTextField(recipe, recipes, 'name');
  const minutes = useNumberField(recipe, recipes, 'minutes');
  const servings = useNumberField(recipe, recipes, 'servings');
  const makeAhead = useAutoSaveChoice({
    name: 'makeAhead',
    saved: recipe.makeAhead,
    save: useCallback((on: boolean) => setMakeAhead(recipe, on), [recipe, setMakeAhead]),
  });
  return (
    <GroupedSection
      messages={[
        ...autoSaveMessages([name.failure, minutes.failure, servings.failure, makeAhead.failure]),
        { text: t('recipes.makeAheadAbout') },
      ]}
    >
      <InputRow label={t('recipes.name')} autoComplete="off" {...name.input} />
      <InputRow label={t('recipes.minutes')} inputMode="decimal" {...minutes.input} />
      <InputRow label={t('recipes.servings')} inputMode="decimal" {...servings.input} />
      <SwitchRow label={t('recipes.makeAhead')} {...makeAhead.control} />
    </GroupedSection>
  );
}

/** «Источник», «Заметка», and the estimates per serving. */
function MoreFields({ recipe, recipes }: FieldsProps) {
  const { t } = useTranslation();
  const source = useTextField(recipe, recipes, 'source');
  const note = useTextField(recipe, recipes, 'note');
  const kcal = useNumberField(recipe, recipes, 'kcal');
  const protein = useNumberField(recipe, recipes, 'protein');
  return (
    <>
      <GroupedSection messages={autoSaveMessages([source.failure, note.failure])}>
        <InputRow
          label={t('recipes.source')}
          autoComplete="off"
          placeholder={t('recipes.sourceExample')}
          {...source.input}
        />
        <TextAreaRow label={t('recipes.note')} {...note.input} />
      </GroupedSection>
      <GroupedSection
        header={t('recipes.perServing')}
        messages={autoSaveMessages([kcal.failure, protein.failure])}
      >
        <InputRow label={t('recipes.kcalField')} inputMode="decimal" {...kcal.input} />
        <InputRow label={t('recipes.proteinField')} inputMode="decimal" {...protein.input} />
      </GroupedSection>
    </>
  );
}

function useTextField(recipe: Recipe, { setText }: Recipes, field: keyof typeof TEXT_MAX) {
  return useAutoSaveText({
    name: field,
    saved: recipe[field] ?? '',
    save: useCallback((text: string) => setText(recipe, field, text), [recipe, field, setText]),
    required: field === 'name',
  });
}

function useNumberField(recipe: Recipe, { setNumber }: Recipes, field: NumberField) {
  const value = recipe[field];
  return useAutoSaveText({
    name: field,
    saved: value === null ? '' : formatNumber(value),
    save: useCallback((text: string) => setNumber(recipe, field, text), [recipe, field, setNumber]),
  });
}
