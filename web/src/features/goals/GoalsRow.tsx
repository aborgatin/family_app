import { useTranslation } from 'react-i18next';
import { GroupedSection, ListRow } from '@/shared/ui';
import { GOALS_PATH } from './goalsPaths';
import { useGoalsSwitch } from './useGoalsSwitch';

/** «Цели и сферы» on Home: a row opening the hub, there only while the Goals switch is on. */
export function GoalsRow() {
  const { t } = useTranslation();
  const { enabled } = useGoalsSwitch();
  if (enabled !== true) return null;
  return (
    <GroupedSection label={t('goals.title')}>
      <ListRow title={t('goals.title')} to={GOALS_PATH} />
    </GroupedSection>
  );
}
