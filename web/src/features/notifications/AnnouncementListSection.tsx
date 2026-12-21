import { useTranslation } from 'react-i18next';
import { GroupedSection, ListRow } from '@/shared/ui';
import { ANNOUNCEMENT_LIST_PATH } from './announcementListPaths';

/** Settings: the one quiet row «Что нового», opening the Announcement list (spec #219). */
export function AnnouncementListSection() {
  const { t } = useTranslation();
  return (
    <GroupedSection>
      <ListRow title={t('announcementList.title')} to={ANNOUNCEMENT_LIST_PATH} />
    </GroupedSection>
  );
}
