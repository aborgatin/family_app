import { useTranslation } from 'react-i18next';
import { GroupedSection, ListRow } from '@/shared/ui';
import { IDEAS_PATH } from './ideasPaths';

/** «Идеи» on Home: a row opening the Ideas, with no count (spec #189 "Home"). */
export function IdeasRow() {
  const { t } = useTranslation();
  return (
    <GroupedSection label={t('ideas.title')}>
      <ListRow title={t('ideas.title')} to={IDEAS_PATH} />
    </GroupedSection>
  );
}
