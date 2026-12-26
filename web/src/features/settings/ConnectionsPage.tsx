import { useTranslation } from 'react-i18next';
import { AssistantsSections } from '@/features/assistants';
import { ShortcutKeysSections } from '@/features/links';
import { Page, Sections } from '@/shared/ui';
import { SETTINGS_PATH } from './settingsPaths';

interface ConnectionsPageProps {
  /** Whether the Member has a Module on (`features/home`); `undefined` until a pull says. */
  useModuleOn: (id: 'links') => boolean | undefined;
}

/**
 * Settings «Подключения» (`/settings/assistants`), what gets into the app from outside: the
 * Assistants, then the phones of «Команда «В Семью»» (while «Ссылки» is on, or while the Member has
 * a Shortcut key, so that a lost phone's can be revoked).
 */
export function ConnectionsPage({ useModuleOn }: ConnectionsPageProps) {
  const { t } = useTranslation();
  const linksOn = useModuleOn('links') === true;
  return (
    <Page
      title={t('settings.connections')}
      back={{ to: SETTINGS_PATH, title: t('settings.title') }}
    >
      <Sections>
        <AssistantsSections />
        <ShortcutKeysSections linksOn={linksOn} />
      </Sections>
    </Page>
  );
}
