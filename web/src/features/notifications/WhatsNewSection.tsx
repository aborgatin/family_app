import { useTranslation } from 'react-i18next';
import { GroupedSection, ListRow } from '@/shared/ui';
import { WHATS_NEW_PATH } from './whatsNewPaths';

/** Settings: the one quiet row «Что нового», opening the Announcement list (spec #219). */
export function WhatsNewSection() {
  const { t } = useTranslation();
  return (
    <GroupedSection>
      <ListRow title={t('whatsNew.title')} to={WHATS_NEW_PATH} />
    </GroupedSection>
  );
}
