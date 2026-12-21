import { useTranslation } from 'react-i18next';
import { ChildFieldsSettings } from '@/features/child-fields';
import { ChildrenSettings } from '@/features/children';
import { MembersSettings } from '@/features/members';
import { Page, Sections } from '@/shared/ui';
import { SETTINGS_PATH } from './settingsPaths';

/**
 * Settings «Взрослые и дети» (`/settings/family`, spec #222), what both Members share, back to
 * «Настройки»: «Дети», «Поля профиля», then «Взрослые» and the Invites.
 */
export function FamilyPage() {
  const { t } = useTranslation();
  return (
    <Page
      title={t('settings.family.title')}
      back={{ to: SETTINGS_PATH, title: t('settings.title') }}
    >
      <Sections>
        <ChildrenSettings />
        <ChildFieldsSettings />
        <MembersSettings />
      </Sections>
    </Page>
  );
}
