import { useTranslation } from 'react-i18next';
import { HOME_PATH } from '@/features/home';
import { reloadPage } from '@/shared/browser';
import { Button, Link, StatusScreen } from '@/shared/ui';

/**
 * In place of a screen that threw (#232). It never reloads by itself: the same error would come
 * back, in a loop.
 */
export function ScreenErrorPage() {
  const { t } = useTranslation();
  return (
    <StatusScreen
      role="alert"
      action={
        <>
          <Button onClick={reloadPage}>{t('screenError.reload')}</Button>
          <Link to={HOME_PATH}>{t('common.toHome')}</Link>
        </>
      }
    >
      {t('screenError.message')}
    </StatusScreen>
  );
}
