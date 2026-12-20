import { useMemo } from 'react';
import { useTranslation } from 'react-i18next';
import { useNextCheckpoint } from '@/features/lists';
import { localDay, monthName, shortDay } from '@/shared/dates';
import { GroupedSection, ListRow } from '@/shared/ui';
import { GOALS_PATH } from './goalsPaths';
import { monthToRate } from './reviewMonth';
import { useAreaRatings } from './useAreaRatings';
import { useGoals } from './useGoals';
import { useGoalsSwitch } from './useGoalsSwitch';

/**
 * «Цели и сферы» on Home: a row opening the hub, there only while the Goals switch is on. Its
 * subtitle (spec #151 "Home row text") is «Оцените ноябрь» in days 1–7 while last month has no Area
 * rating, whatever the Notifications switch; otherwise the nearest checkpoint, «Записаться на забег
 * · 3 янв.»: the earliest open step with a Due date of an ACTIVE Goal, overdue included; otherwise
 * none. Until the ratings are read it has none, so the checkpoint never flashes before «Оцените».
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
  const ratings = useAreaRatings().load;
  if (enabled !== true) return null;
  const toRate =
    ratings.status === 'ready'
      ? monthToRate(new Date(), new Set(ratings.value.map((rating) => rating.month)))
      : undefined;
  const subtitle =
    ratings.status !== 'ready'
      ? undefined
      : toRate !== undefined
        ? t('goals.home.rate', { month: monthName(toRate) })
        : checkpoint &&
          t('goals.home.checkpoint', {
            text: checkpoint.text,
            day: shortDay(localDay(checkpoint.dueDate), new Date()),
          });
  return (
    <GroupedSection label={t('goals.title')}>
      <ListRow
        title={t('goals.title')}
        to={GOALS_PATH}
        subtitle={subtitle}
      />
    </GroupedSection>
  );
}
