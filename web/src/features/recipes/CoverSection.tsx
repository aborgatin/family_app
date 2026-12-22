import { useState } from 'react';
import { useTranslation } from 'react-i18next';
import { asApiError, errorMessage, NETWORK_UNAVAILABLE, type ErrorMessage } from '@/shared/api';
import { ConfirmRow, CoverHeader, FileRow, GroupedSection } from '@/shared/ui';
import { RecipeCover } from './RecipeCover';
import { COVER_MAX_SIZE, COVER_TYPES } from './recipeLimits';
import type { Recipe, useRecipes } from './useRecipes';

interface CoverSectionProps {
  recipe: Recipe;
  recipes: Pick<ReturnType<typeof useRecipes>, 'setCover' | 'removeCover'>;
}

/**
 * The Recipe's cover on its form: the picture, when it has one, and «Фото», which uploads the
 * chosen photo at once and needs the internet, unlike the rest of the form. «Убрать фото» asks.
 */
export function CoverSection({ recipe, recipes }: CoverSectionProps) {
  const { t } = useTranslation();
  const [uploading, setUploading] = useState(false);
  const [failure, setFailure] = useState<ErrorMessage>();
  const covered = recipe.coverId !== null;

  async function upload(photo: File) {
    if (photo.size > COVER_MAX_SIZE) {
      setFailure({ key: 'errors.recipeCoverTooLarge', values: {} });
      return;
    }
    setFailure(undefined);
    setUploading(true);
    try {
      await recipes.setCover(recipe, photo);
    } catch (error: unknown) {
      const apiError = asApiError(error);
      setFailure(
        apiError.code === NETWORK_UNAVAILABLE
          ? { key: 'recipes.coverNeedsInternet', values: {} }
          : errorMessage(apiError),
      );
    } finally {
      setUploading(false);
    }
  }

  return (
    <>
      {covered && <CoverHeader picture={<RecipeCover recipe={recipe} />} />}
      <GroupedSection
        messages={[
          failure !== undefined && {
            row: 'cover',
            text: t(failure.key, failure.values),
            tone: 'error',
            announce: true,
          },
        ]}
      >
        <FileRow
          label={t('recipes.cover')}
          name="cover"
          accept={COVER_TYPES}
          value={t(
            uploading
              ? 'recipes.coverUploading'
              : covered
                ? 'recipes.coverReplace'
                : 'recipes.coverChoose',
          )}
          atOnce
          disabled={uploading}
          onChange={(photo) => {
            if (photo !== undefined) void upload(photo);
          }}
        />
        {covered && (
          <ConfirmRow
            title={t('recipes.removeCover')}
            confirm={{
              title: t('recipes.confirmRemoveCover'),
              action: t('recipes.removeCoverYes'),
            }}
            onConfirm={() => {
              setFailure(undefined);
              void recipes.removeCover(recipe);
            }}
          />
        )}
      </GroupedSection>
    </>
  );
}
