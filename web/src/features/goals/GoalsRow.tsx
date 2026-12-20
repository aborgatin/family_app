import { useMemo } from 'react';
import { useTranslation } from 'react-i18next';
import { useNextCheckpoint } from '@/features/lists';
import { localDay, shortDay } from '@/shared/dates';
import { GroupedSection, ListRow } from '@/shared/ui';
import { GOALS_PATH } from './goalsPaths';
import { useGoals } from './useGoals';
import { useGoalsSwitch } from './useGoalsSwitch';

/**
 * «Цели и сферы» on Home: a row opening the hub, there only while the Goals switch is on. Its
 * subtitle is the nearest checkpoint, «Записаться на забег · 3 янв.»: the earliest open step with
 * a Due date of an ACTIVE Goal, overdue included; none without one.
 */
export function GoalsRow() {
  const { t } = useTranslation();
  const { enabled } = useGoalsSwitch();
  const { load } = useGoals();
  const active = useMemo(
    () =>
      new Set(
        load.status === 'ready'
          ? load.value.filter((goal) => goal.status === 'ACTIVE').map((goal) => goal.id)
          : [],
      ),
    [load],
  );
  const checkpoint = useNextCheckpoint(active);
  if (enabled !== true) return null;
  return (
    <GroupedSection label={t('goals.title')}>
      <ListRow
        title={t('goals.title')}
        to={GOALS_PATH}
        subtitle={
          checkpoint &&
          t('goals.home.checkpoint', {
            text: checkpoint.text,
            day: shortDay(localDay(checkpoint.dueDate), new Date()),
          })
        }
      />
    </GroupedSection>
  );
}
