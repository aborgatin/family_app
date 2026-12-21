import { useTranslation } from 'react-i18next';
import { CHILD_FIELDS_SETTINGS_PATH } from '@/features/child-fields';
import { ChildrenSettings, useAddChild } from '@/features/children';
import { useMembersSettings } from '@/features/members';
import { GroupedSection, ListRow, NavMenu, Page, Sections } from '@/shared/ui';
import { SETTINGS_PATH } from './settingsPaths';

/**
 * Settings «Взрослые и дети» (`/settings/family`, spec #222), what both Members share, back to
 * «Настройки»: «Дети», the row «Поля профиля» (its own screen, #227), then «Взрослые» with the
 * active Invites. The nav bar's «+»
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
        <GroupedSection
          label={t('settings.childFields')}
          messages={[{ text: t('settings.family.childFieldsAbout') }]}
        >
          <ListRow title={t('settings.childFields')} to={CHILD_FIELDS_SETTINGS_PATH} />
        </GroupedSection>
        {members.section}
      </Sections>
    </Page>
  );
}
