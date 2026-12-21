import { useTranslation } from 'react-i18next';
import { GroupedSection, IconSquare, ListRow } from '@/shared/ui';
import { ANNOUNCEMENT_LIST_PATH } from './announcementListPaths';

/**
 * Settings: the one quiet row «Что нового», last, opening the Announcement list (spec #219; its
 * icon since #223).
 */
export function AnnouncementListSection() {
  const { t } = useTranslation();
  return (
    <GroupedSection>
      <ListRow
        leading={<IconSquare icon="gift" color="orange" />}
        title={t('announcementList.title')}
        to={ANNOUNCEMENT_LIST_PATH}
      />
    </GroupedSection>
  );
}
