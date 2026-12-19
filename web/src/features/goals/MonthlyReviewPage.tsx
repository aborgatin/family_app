import { useCallback } from 'react';
import { useTranslation } from 'react-i18next';
import { Navigate, useParams } from 'react-router';
import { isMonth, monthAndYear, previousMonth } from '@/shared/dates';
import {
  GroupedSection,
  LoadingRow,
  Page,
  Sections,
  SelectRow,
  useAutoSaveChoice,
  useReportFailure,
  useRowFailures,
  type ReportFailure,
} from '@/shared/ui';
import { GOALS_PATH } from './goalsPaths';
import { isRatable } from './reviewMonth';
import { useAreaRatings, valueOf } from './useAreaRatings';
import { useGoalsSwitch } from './useGoalsSwitch';
import { useLifeAreas, type LifeArea } from './useLifeAreas';

interface MonthlyReviewPageProps {
  /** Path of Home, where the screen goes while the Goals switch is off. */
  homePath: string;
}

/**
 * A Monthly review «Итоги: ноябрь 2026» (`/goals/reviews/:month`), back to the hub: for now only
 * «Оценки», a 1–10 select per Life area. Months other than the current and the previous one are
 * read-only. A path that is no month goes to the hub; while the Goals switch is off, to Home.
 */
export function MonthlyReviewPage({ homePath }: MonthlyReviewPageProps) {
  const { t } = useTranslation();
  const { month = '' } = useParams();
  const { enabled } = useGoalsSwitch();
  if (enabled === false) return <Navigate to={homePath} replace />;
  if (!isMonth(month)) return <Navigate to={GOALS_PATH} replace />;
  return (
    <Page
      title={t('goals.review.title', { month: monthAndYear(month) })}
      back={{ to: GOALS_PATH, title: t('goals.title') }}
    >
      <Sections>
        <RatingsSection month={month} />
      </Sections>
    </Page>
  );
}

/** The rating's choices: «—» (none), then 1 to 10. */
function useRatingOptions() {
  const { t } = useTranslation();
  return [
    { value: '', label: t('goals.review.unrated') },
    ...Array.from({ length: 10 }, (_, index) => ({
      value: String(index + 1),
      label: String(index + 1),
    })),
  ];
}

function RatingsSection({ month }: { month: string }) {
  const { t } = useTranslation();
  const areas = useLifeAreas().load;
  const { load: ratings, rate } = useAreaRatings();
  const failures = useRowFailures();
  const options = useRatingOptions();
  const ratable = isRatable(month, new Date());

  const loaded = areas.status === 'ready' && ratings.status === 'ready';
  const lifeAreas = areas.status === 'ready' ? areas.value : [];
  const values = ratings.status === 'ready' ? ratings.value : [];

  return (
    <GroupedSection
      header={t('goals.review.ratings')}
      messages={[
        ...failures.messages,
        loaded && lifeAreas.length === 0 && { text: t('goals.areas.empty') },
      ]}
    >
      {!loaded ? (
        <LoadingRow />
      ) : (
        lifeAreas.map((area) => (
          <RatingRow
            key={area.id}
            area={area}
            month={month}
            value={valueOf(values, area, month)}
            before={valueOf(values, area, previousMonth(month))}
            options={options}
            disabled={!ratable}
            rate={rate}
            onFailure={failures.report}
          />
        ))
      )}
    </GroupedSection>
  );
}

interface RatingRowProps {
  area: LifeArea;
  month: string;
  /** This month's rating, `null` without one. */
  value: number | null;
  /** The previous month's, shown as «было N». */
  before: number | null;
  options: readonly { value: string; label: string }[];
  disabled: boolean;
  rate: (area: LifeArea, month: string, value: number | null) => Promise<number | null>;
  onFailure: ReportFailure;
}

function RatingRow({
  area,
  month,
  value,
  before,
  options,
  disabled,
  rate,
  onFailure,
}: RatingRowProps) {
  const { t } = useTranslation();
  const save = useCallback(
    async (choice: string) =>
      choiceOf(await rate(area, month, choice === '' ? null : Number(choice))),
    [area, month, rate],
  );
  const choice = useAutoSaveChoice({ name: area.id, saved: choiceOf(value), save });
  useReportFailure(onFailure, area.id, choice.failure);
  return (
    <SelectRow
      label={area.name}
      options={options}
      {...choice.control}
      disabled={disabled}
      {...(area.anchor !== null && { subtitle: area.anchor })}
      {...(before !== null && { hint: t('goals.review.was', { value: before }) })}
    />
  );
}

function choiceOf(value: number | null): string {
  return value === null ? '' : String(value);
}
