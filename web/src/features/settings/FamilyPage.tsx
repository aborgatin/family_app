import { useTranslation } from 'react-i18next';
import { ChildFieldsSettings } from '@/features/child-fields';
import { ChildrenSettings, useAddChild } from '@/features/children';
import { useMembersSettings } from '@/features/members';
import { NavMenu, Page, Sections } from '@/shared/ui';
import { SETTINGS_PATH } from './settingsPaths';

/**
 * Settings «Взрослые и дети» (`/settings/family`, spec #222), what both Members share, back to
 * «Настройки»: «Дети», «Поля профиля», then «Взрослые» with the active Invites. The nav bar's «+»
 * «Добавить» has «Добавить ребёнка» and «Пригласить взрослого» (#226).
 */
export function FamilyPage() {
  const { t } = useTranslation();
  const addChild = useAddChild();
  const members = useMembersSettings();
  return (
    <Page
      title={t('settings.family.title')}
      back={{ to: SETTINGS_PATH, title: t('settings.title') }}
      actions={
        <NavMenu
          label={t('settings.family.add')}
          icon="add"
          items={[addChild.item, members.inviteItem]}
        />
      }
    >
      {addChild.sheet}
      <Sections>
        <ChildrenSettings />
        <ChildFieldsSettings />
        {members.section}
      </Sections>
    </Page>
  );
}
