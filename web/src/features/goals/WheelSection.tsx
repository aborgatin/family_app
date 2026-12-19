import { useTranslation } from 'react-i18next';
import { useNavigate } from 'react-router';
import { monthName, previousMonth } from '@/shared/dates';
import { GroupedSection, ListRow, LoadingRow, RadarWheel } from '@/shared/ui';
import { reviewPath } from './goalsPaths';
import { defaultReviewMonth } from './reviewMonth';
import { useAreaRatings, valueOf } from './useAreaRatings';
import { useLifeAreas } from './useLifeAreas';

/**
 * The hub's wheel card «Колесо сфер»: the Life areas' radar of the latest rated month (solid) over
 * the month before it (dashed), the months named under it («ноябрь · октябрь»), and «Итоги месяца»,
 * which opens the Monthly review of the month by default (`defaultReviewMonth`).
 */
export function WheelSection() {
  const { t } = useTranslation();
  const navigate = useNavigate();
  const areas = useLifeAreas().load;
  const ratings = useAreaRatings().load;

  if (areas.status !== 'ready' || ratings.status !== 'ready') {
    return (
      <GroupedSection header={t('goals.wheel.title')}>
        <LoadingRow />
      </GroupedSection>
    );
  }

  const rated = new Set(ratings.value.map((rating) => rating.month));
  const latest = [...rated].sort().at(-1);
  const before = latest === undefined ? undefined : previousMonth(latest);
  const caption =
    latest === undefined
      ? t('goals.wheel.none')
      : before !== undefined && rated.has(before)
        ? t('goals.wheel.months', { latest: monthName(latest), previous: monthName(before) })
        : monthName(latest);
  const valuesIn = (month: string | undefined) =>
    areas.value.map((area) => (month === undefined ? null : valueOf(ratings.value, area, month)));

  return (
    <GroupedSection header={t('goals.wheel.title')}>
      <RadarWheel
        label={t('goals.wheel.title')}
        spokes={areas.value.map((area) => area.name)}
        latest={valuesIn(latest)}
        {...(before !== undefined && rated.has(before) && { previous: valuesIn(before) })}
        caption={caption}
      />
      <ListRow
        accent
        title={t('goals.review.open')}
        onClick={() => {
          void navigate(reviewPath(defaultReviewMonth(new Date(), rated)));
        }}
      />
    </GroupedSection>
  );
}
