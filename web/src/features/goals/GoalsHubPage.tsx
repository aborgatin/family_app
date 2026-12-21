import { useTranslation } from 'react-i18next';
import { Button, EmptyState, NavMenu, Page, Sections, useAutoSaveChoice } from '@/shared/ui';
import { GOALS_AREAS_PATH, GOALS_REVIEWS_PATH } from './goalsPaths';
import { useGoalsSwitch } from './useGoalsSwitch';
import { GoalsOfYear } from './GoalsOfYear';
import { HabitsToday } from './HabitsToday';
import { WheelSection } from './WheelSection';

interface GoalsHubPageProps {
  /** Path of Home, where the screen goes back to. */
  homePath: string;
}

/**
 * The hub «Цели и сферы» (`/goals`): the wheel card (`WheelSection`), today's Habits
 * (`HabitsToday`), then the year's Goals (`GoalsOfYear`); its «⋯» menu has «Сферы» and «Все
 * итоги». While the Goals switch is off (also when it goes off on another device) it offers
 * to turn it on instead, whose «Включить» turns the switch on as Settings does and shows the hub.
 */
export function GoalsHubPage({ homePath }: GoalsHubPageProps) {
  const { t } = useTranslation();
  const { enabled } = useGoalsSwitch();
  return (
    <Page
      title={t('goals.title')}
      back={{ to: homePath, title: t('app.name') }}
      {...(enabled === true && {
        actions: (
          <NavMenu
            label={t('ui.more')}
            items={[
              { label: t('goals.areas.title'), to: GOALS_AREAS_PATH },
              { label: t('goals.review.all'), to: GOALS_REVIEWS_PATH },
            ]}
          />
        ),
      })}
    >
      {enabled === undefined ? (
        <EmptyState role="status">{t('common.loading')}</EmptyState>
      ) : enabled ? (
        <Sections>
          <WheelSection />
          <HabitsToday />
          <GoalsOfYear />
        </Sections>
      ) : (
        <TurnOnOffer />
      )}
    </Page>
  );
}

/** The `name` of the save, for its failure. */
const TURN_ON = 'goalsTurnOn';

/** «Оценивайте сферы жизни…» and «Включить»: turns the switch on (online only), then the hub shows. */
function TurnOnOffer() {
  const { t } = useTranslation();
  const { turn } = useGoalsSwitch();
  const { control, failure, busy } = useAutoSaveChoice({
    name: TURN_ON,
    saved: false,
    save: turn,
    offlineMessage: t('goals.needsInternet'),
  });
  return (
    <EmptyState
      icon="target"
      action={
        <Button
          variant="primary"
          disabled={busy}
          onClick={() => {
            control.onChange(true);
          }}
        >
          {t('goals.offer.turnOn')}
        </Button>
      }
      {...(failure !== undefined && { error: failure.message })}
    >
      {t('goals.offer.text')}
    </EmptyState>
  );
}
