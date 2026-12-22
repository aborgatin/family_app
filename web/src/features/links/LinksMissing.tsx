import { useTranslation } from 'react-i18next';
import { EmptyState, Page } from '@/shared/ui';
import { LINKS_PATH } from './linksPaths';

interface LinksMissingProps {
  loading: boolean;
  /** Already translated: «Такой папки нет», «Такой ссылки нет». */
  text: string;
}

/**
 * What a Folder's or a Link's screen shows without it: loading, or that there is no such one
 * (unknown, deleted, or in a Folder made Private by its Owner), back to «Ссылки».
 */
export function LinksMissing({ loading, text }: LinksMissingProps) {
  const { t } = useTranslation();
  const title = t('links.title');
  return (
    <Page title={title} back={{ to: LINKS_PATH, title }}>
      {loading ? (
        <EmptyState role="status">{t('common.loading')}</EmptyState>
      ) : (
        <EmptyState role="alert">{text}</EmptyState>
      )}
    </Page>
  );
}
