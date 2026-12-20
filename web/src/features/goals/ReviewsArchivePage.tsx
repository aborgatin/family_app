import { useTranslation } from 'react-i18next';
import { Navigate } from 'react-router';
import { monthAndYear } from '@/shared/dates';
import { GroupedSection, ListRow, LoadingRow, Page, Sections } from '@/shared/ui';
import { GOALS_PATH, reviewPath } from './goalsPaths';
import { archiveMonths } from './reviewMonth';
import { useAreaRatings } from './useAreaRatings';
import { useGoalsSwitch } from './useGoalsSwitch';
import { useMonthlyReviews } from './useMonthlyReviews';

interface ReviewsArchivePageProps {
  /** Path of Home, where the screen goes while the Goals switch is off. */
  homePath: string;
}

/**
 * The archive «Итоги» (`/goals/reviews`, from «⋯» → «Все итоги» on the hub), back to the hub: the
 * months newest first (`archiveMonths`), each opening its Monthly review «Декабрь 2026». While the
 * Goals switch is off it goes to Home.
 */
export function ReviewsArchivePage({ homePath }: ReviewsArchivePageProps) {
  const { t } = useTranslation();
  const { enabled } = useGoalsSwitch();
  const ratings = useAreaRatings().load;
  const reviews = useMonthlyReviews().load;
  if (enabled === false) return <Navigate to={homePath} replace />;
  const ready = ratings.status === 'ready' && reviews.status === 'ready';
  const months = ready
    ? archiveMonths(new Date(), [
        ...ratings.value.map(({ month }) => month),
        ...reviews.value.map(({ month }) => month),
      ])
    : [];
  return (
    <Page title={t('goals.review.archive')} back={{ to: GOALS_PATH, title: t('goals.title') }}>
      <Sections>
        <GroupedSection label={t('goals.review.archive')}>
          {!ready ? (
            <LoadingRow />
          ) : (
            months.map((month) => (
              <ListRow
                key={month}
                title={capitalized(monthAndYear(month))}
                to={reviewPath(month)}
              />
            ))
          )}
        </GroupedSection>
      </Sections>
    </Page>
  );
}

/** «Декабрь 2026» from «декабрь 2026». */
function capitalized(text: string): string {
  return text.charAt(0).toUpperCase() + text.slice(1);
}
