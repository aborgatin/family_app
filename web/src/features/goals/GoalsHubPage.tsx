import { useTranslation } from 'react-i18next';
import { Navigate } from 'react-router';
import { EmptyState, NavMenu, Page, Sections } from '@/shared/ui';
import { GOALS_AREAS_PATH, GOALS_REVIEWS_PATH } from './goalsPaths';
import { useGoalsSwitch } from './useGoalsSwitch';
import { GoalsOfYear } from './GoalsOfYear';
import { HabitsToday } from './HabitsToday';
import { WheelSection } from './WheelSection';

interface GoalsHubPageProps {
  /** Path of Home, where the screen goes back to, and where it goes while the switch is off. */
  homePath: string;
}

/**
 * The hub «Цели и сферы» (`/goals`): the wheel card (`WheelSection`), today's Habits
 * (`HabitsToday`), then the year's Goals (`GoalsOfYear`); its «⋯» menu has «Сферы» and «Все
 * итоги». Not reachable while the Goals switch is off: it goes to Home, also when the switch
 * goes off on another device.
 */
export function GoalsHubPage({ homePath }: GoalsHubPageProps) {
  const { t } = useTranslation();
  const { enabled } = useGoalsSwitch();
  if (enabled === false) return <Navigate to={homePath} replace />;
  return (
    <Page
      title={t('goals.title')}
      back={{ to: homePath, title: t('app.name') }}
      actions={
        <NavMenu
          label={t('goals.more')}
          items={[
            { label: t('goals.areas.title'), to: GOALS_AREAS_PATH },
            { label: t('goals.review.all'), to: GOALS_REVIEWS_PATH },
          ]}
        />
      }
    >
      {enabled === undefined ? (
        <EmptyState role="status">{t('common.loading')}</EmptyState>
      ) : (
        <Sections>
          <WheelSection />
          <HabitsToday />
          <GoalsOfYear />
        </Sections>
      )}
    </Page>
  );
}
