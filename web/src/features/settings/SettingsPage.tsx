import { useTranslation } from 'react-i18next';
import { ASSISTANTS_SETTINGS_PATH, useConnectedAssistantNames } from '@/features/assistants';
import { useSession } from '@/features/auth';
import {
  DEVICE_VIDEOS_PATH,
  SHORTCUT_SETTINGS_PATH,
  useDeviceVideosSize,
  useHasShortcutKey,
} from '@/features/links';
import { MEDICINES_SETTINGS_PATH } from '@/features/medical';
import { AnnouncementListSection } from '@/features/notifications';
import { formatFileSize } from '@/shared/numbers';
import { GroupedSection, IconSquare, Initials, ListRow, Page, Sections } from '@/shared/ui';
import { NewYearRow } from './NewYearRow';
import {
  SETTINGS_FAMILY_PATH,
  SETTINGS_NOTIFICATIONS_PATH,
  SETTINGS_PROFILE_PATH,
} from './settingsPaths';
import { SwipeDebugRow } from './SwipeDebugRow';
import { ThemeRow } from './ThemeRow';

interface SettingsPageProps {
  /** Path of Home, where the screen goes back to. */
  homePath: string;
  /** Path of the screen «Главный экран» (`features/home`, which imports this feature). */
  homeChoicesPath: string;
  /** Whether the Member has a Module on (`features/home` too); `undefined` until a pull says. */
  useModuleOn: (id: 'links') => boolean | undefined;
}

/**
 * The Settings screen (`/settings`), «Настройки», a short table of contents (spec #222): the
 * profile card; «Уведомления», «Ассистенты», «Команда «В Семью»» (while «Ссылки» is on, or while the
 * Member has a Shortcut key, so that a lost phone's can be revoked), «Главный экран», «Тема» and
 * «Новогодний режим», «Отладка свайпов», «Видео на устройстве» (while there are any); «Общее для семьи» («Взрослые и
 * дети», «Лекарства»); then «Что нового». Each row but «Тема» and the switches opens its own
 * screen; a value on the right only ever shows a state, never a count.
 */
export function SettingsPage({ homePath, homeChoicesPath, useModuleOn }: SettingsPageProps) {
  const { t } = useTranslation();
  const videosSize = useDeviceVideosSize();
  const member = useSession().session.member;
  const assistants = useConnectedAssistantNames();
  const linksOn = useModuleOn('links') === true;
  const hasShortcutKey = useHasShortcutKey();
  return (
    <Page title={t('settings.title')} back={{ to: homePath, title: t('app.name') }}>
      <Sections>
        {member !== null && (
          <GroupedSection label={t('settings.profile.title')}>
            <ListRow
              leading={<Initials name={member.displayName} large />}
              title={member.displayName}
              subtitle={t('settings.profile.card')}
              to={SETTINGS_PROFILE_PATH}
            />
          </GroupedSection>
        )}
        <GroupedSection>
          <ListRow
            leading={<IconSquare icon="bell" color="red" />}
            title={t('settings.notifications.title')}
            value={
              member?.notificationsEnabled === true
                ? t('settings.notifications.on')
                : t('settings.notifications.off')
            }
            to={SETTINGS_NOTIFICATIONS_PATH}
          />
          <ListRow
            leading={<IconSquare icon="sparkles" color="teal" />}
            title={t('assistants.settings.title')}
            {...(assistants !== undefined && { value: assistants })}
            to={ASSISTANTS_SETTINGS_PATH}
          />
          {(linksOn || hasShortcutKey) && (
            <ListRow
              leading={<IconSquare icon="link" color="indigo" />}
              title={t('links.shortcut.title')}
              to={SHORTCUT_SETTINGS_PATH}
            />
          )}
          <ListRow
            leading={<IconSquare icon="home" color="green" />}
            title={t('home.choices.title')}
            to={homeChoicesPath}
          />
          <ThemeRow />
          <NewYearRow />
          <SwipeDebugRow />
          {videosSize > 0 && (
            <ListRow
              leading={<IconSquare icon="video" color="indigo" />}
              title={t('links.video.device.title')}
              value={formatFileSize(videosSize)}
              to={DEVICE_VIDEOS_PATH}
            />
          )}
        </GroupedSection>
        <GroupedSection header={t('settings.shared')}>
          <ListRow
            leading={<IconSquare icon="shared" color="blue" />}
            title={t('settings.family.title')}
            to={SETTINGS_FAMILY_PATH}
          />
          <ListRow
            leading={<IconSquare icon="pill" color="pink" />}
            title={t('medicines.title')}
            to={MEDICINES_SETTINGS_PATH}
          />
        </GroupedSection>
        <AnnouncementListSection />
      </Sections>
    </Page>
  );
}
