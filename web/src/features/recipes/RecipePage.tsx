import { useState } from 'react';
import { useTranslation } from 'react-i18next';
import { useParams } from 'react-router';
import { isLink, linkText } from '@/shared/links';
import {
  CoverHeader,
  GroupedSection,
  Link,
  ListRow,
  Page,
  Sections,
  StepperRow,
  TextRow,
  Toast,
} from '@/shared/ui';
import { amountFor } from './amounts';
import { NoRecipe } from './NoRecipe';
import { RecipeCover } from './RecipeCover';
import { NUMBER_RANGE } from './recipeLimits';
import { RECIPES_PATH, recipeEditPath } from './recipesPaths';
import { recipeByline } from './recipeTexts';
import { ToShoppingSheet } from './ToShoppingSheet';
import { isNameOnly, useRecipe, type Recipe } from './useRecipes';
import type { AddedToShopping } from './useToShopping';

/**
 * A Recipe's screen (`/recipes/:recipeId`), back to the Recipes: its picture, «В избранные» (the
 * same button takes it back out) and «В покупки» (`ToShoppingSheet`), then what it has of the
 * Ingredients, the steps, the note, the source and the estimates per serving; what it doesn't have
 * isn't shown. «Изменить» opens its form. An unknown Recipe, or one deleted while the screen is
 * open, says so.
 */
export function RecipePage() {
  const { t } = useTranslation();
  const { recipeId } = useParams();
  const { load, recipe, setFavourite } = useRecipe(recipeId);
  const [toShopping, setToShopping] = useState(false);
  const [added, setAdded] = useState<AddedToShopping>();
  if (recipe === undefined) return <NoRecipe loading={load.status === 'loading'} />;

  const { source, note, steps, ingredients } = recipe;
  const byline = recipeByline(t, recipe);
  return (
    <Page
      title={recipe.name}
      {...(byline !== undefined && { subtitle: byline })}
      back={{ to: RECIPES_PATH, title: t('recipes.title') }}
      actions={<Link to={recipeEditPath(recipe.id)}>{t('recipes.edit')}</Link>}
    >
      {toShopping && (
        <ToShoppingSheet
          recipe={recipe}
          onAdded={setAdded}
          onClose={() => {
            setToShopping(false);
          }}
        />
      )}
      <Toast
        tone="info"
        message={
          added === undefined
            ? undefined
            : t(added.count === 0 ? 'recipes.shopping.linked' : 'recipes.shopping.added', {
                ...added,
              })
        }
        onClose={() => {
          setAdded(undefined);
        }}
      />
      <Sections>
        <CoverHeader picture={<RecipeCover recipe={recipe} />} />
        <GroupedSection>
          <ListRow
            accent
            title={t(recipe.favourite ? 'recipes.fromFavourites' : 'recipes.toFavourites')}
            onClick={() => void setFavourite(recipe, !recipe.favourite)}
          />
          {ingredients.length > 0 && (
            <ListRow
              accent
              title={t('recipes.shopping.title')}
              onClick={() => {
                setAdded(undefined);
                setToShopping(true);
              }}
            />
          )}
        </GroupedSection>
        {isNameOnly(recipe) && (
          <GroupedSection messages={[{ text: t('recipes.nameOnly') }]}>
            <ListRow to={recipeEditPath(recipe.id)} title={t('recipes.fillIn')} />
          </GroupedSection>
        )}
        {/* Starts over from the stored servings when they change, here or on another device. */}
        {ingredients.length > 0 && (
          <Ingredients key={`${recipe.id} ${String(recipe.servings)}`} recipe={recipe} />
        )}
        {ingredients.length === 0 && recipe.servings !== null && (
          <GroupedSection>
            <ListRow title={t('recipes.servings')} value={String(recipe.servings)} />
          </GroupedSection>
        )}
        {steps.length > 0 && (
          <GroupedSection header={t('recipes.steps')}>
            {steps.map((step, index) => (
              <TextRow key={step.id} number={index + 1} text={step.text} />
            ))}
          </GroupedSection>
        )}
        {note !== null && (
          <GroupedSection header={t('recipes.note')}>
            <TextRow text={note} />
          </GroupedSection>
        )}
        {source !== null && (
          <GroupedSection header={t('recipes.source')}>
            {isLink(source) ? (
              <ListRow href={source} title={linkText(source)} />
            ) : (
              <TextRow text={source} />
            )}
          </GroupedSection>
        )}
        <PerServing recipe={recipe} />
      </Sections>
    </Page>
  );
}

/**
 * «Ингредиенты», with a stepper of the servings on top when the Recipe has them: it rescales the
 * amounts shown, on this screen only, and changes nothing saved.
 */
function Ingredients({ recipe }: { recipe: Recipe }) {
  const { t } = useTranslation();
  const [shown, setShown] = useState(recipe.servings);
  const servings =
    recipe.servings === null || shown === null ? undefined : { stored: recipe.servings, shown };
  const [min, max] = NUMBER_RANGE.servings;
  return (
    <GroupedSection header={t('recipes.ingredients')}>
      {servings !== undefined && (
        <StepperRow
          label={t('recipes.servings')}
          value={servings.shown}
          min={min}
          max={max}
          onChange={setShown}
          lessLabel={t('recipes.lessServings')}
          moreLabel={t('recipes.moreServings')}
        />
      )}
      {recipe.ingredients.map((ingredient) => (
        <ListRow
          key={ingredient.id}
          title={ingredient.name}
          wrapTitle
          subtitle={ingredient.remark ?? undefined}
          wrapSubtitle="words"
          value={amountFor(ingredient, servings)}
        />
      ))}
    </GroupedSection>
  );
}

/** «На порцию»: the estimates, always with ≈. */
function PerServing({ recipe: { kcal, protein } }: { recipe: Recipe }) {
  const { t } = useTranslation();
  if (kcal === null && protein === null) return null;
  return (
    <GroupedSection header={t('recipes.perServing')}>
      {kcal !== null && (
        <ListRow title={t('recipes.kcal')} value={t('recipes.kcalValue', { n: kcal })} />
      )}
      {protein !== null && (
        <ListRow title={t('recipes.protein')} value={t('recipes.proteinValue', { n: protein })} />
      )}
    </GroupedSection>
  );
}
