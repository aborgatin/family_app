import { useTranslation } from 'react-i18next';
import { GroupedSection, ListRow } from '@/shared/ui';
import { cardPath } from './medicalPaths';

/**
 * «Медкарта» on the Child page: a row opening the Child's Medical card. (Home opens the Member's
 * own card from its «Медкарта» tile.)
 */
export function MedicalCardRow({ childId }: { childId: string }) {
  const { t } = useTranslation();
  return (
    <GroupedSection label={t('medical.title')}>
      <ListRow title={t('medical.title')} to={cardPath({ childId })} />
    </GroupedSection>
  );
}
