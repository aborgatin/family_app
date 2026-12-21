import { useTranslation } from 'react-i18next';
import { NewIdeasSection } from '@/features/ideas';
import { NotificationsSection } from '@/features/notifications';
import { Page, Sections } from '@/shared/ui';
import { SETTINGS_PATH } from './settingsPaths';

/**
 * Settings «Уведомления» (`/settings/notifications`, spec #222), back to «Настройки»: the
 * Notifications switch and this device, then the New Ideas switch «Новые идеи».
 */
export function NotificationsPage() {
  const { t } = useTranslation();
  return (
    <Page
      title={t('settings.notifications.title')}
      back={{ to: SETTINGS_PATH, title: t('settings.title') }}
    >
      <Sections>
        <NotificationsSection />
        <NewIdeasSection />
      </Sections>
    </Page>
  );
}
