import { useTranslation } from 'react-i18next';
import { LogoutSection } from '@/features/auth';
import { useDeviceVideosSize } from '@/features/links';
import { ProfileSettings } from '@/features/members';
import { Page, Sections } from '@/shared/ui';
import { SETTINGS_PATH } from './settingsPaths';

/**
 * Settings «Профиль» (`/settings/profile`, spec #222), back to «Настройки»: «Имя» and «Пол»,
 * «Изменить пароль ›», then «Выйти» with «Вы вошли как …», which warns when videos are saved on this
 * device, as they go.
 */
export function ProfilePage() {
  const { t } = useTranslation();
  const videosOnDevice = useDeviceVideosSize() > 0;
  return (
    <Page
      title={t('settings.profile.title')}
      back={{ to: SETTINGS_PATH, title: t('settings.title') }}
    >
      <Sections>
        <ProfileSettings />
        <LogoutSection
          warning={videosOnDevice ? t('links.video.device.logoutWarning') : undefined}
        />
      </Sections>
    </Page>
  );
}
