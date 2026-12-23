import { useTranslation } from 'react-i18next';
import { EmptyState, Page } from '@/shared/ui';
import { RECIPES_PATH } from './recipesPaths';

/** In place of a Recipe's screen or form: still loading, or there is no such Recipe (any more). */
export function NoRecipe({ loading }: { loading: boolean }) {
  const { t } = useTranslation();
  return (
    <Page title={t('recipes.pageTitle')} back={{ to: RECIPES_PATH, title: t('recipes.title') }}>
      <EmptyState role="status">{loading ? t('common.loading') : t('recipes.notFound')}</EmptyState>
    </Page>
  );
}
