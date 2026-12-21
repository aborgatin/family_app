import { useCallback, useState } from 'react';
import { useTranslation } from 'react-i18next';
import {
  ActionSheet,
  Button,
  EmptyState,
  NavMenu,
  Page,
  Sections,
  Toast,
  useAutoSaveAction,
} from '@/shared/ui';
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
  const turnOff = useTurnOff();
  return (
    <Page
      title={t('goals.title')}
      back={{ to: homePath, title: t('app.name') }}
      actions={
        enabled === true ? (
          <NavMenu
            label={t('ui.more')}
            items={[
              { label: t('goals.areas.title'), to: GOALS_AREAS_PATH },
              { label: t('goals.review.all'), to: GOALS_REVIEWS_PATH },
              { label: t('goals.turnOff.menu'), onSelect: turnOff.ask },
            ]}
          />
        ) : undefined
      }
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
      <ActionSheet
        open={turnOff.asking}
        onOpenChange={turnOff.setAsking}
        title={t('goals.turnOff.question')}
        message={t('goals.turnOff.message')}
        actions={[{ label: t('goals.turnOff.action'), destructive: true, onSelect: turnOff.run }]}
      />
      <Toast message={turnOff.failure} onClose={turnOff.dismiss} />
    </Page>
  );
}

/** The `name`s of the saves turning Goals on and off, for their failures. */
const TURN_ON = 'goalsTurnOn';
const TURN_OFF = 'goalsTurnOff';

/**
 * «Выключить цели»: `ask` opens the sheet, whose «Выключить» `run`s the switch off (online only);
 * the hub then shows its offer by itself. A failure shows as a `Toast` («Нужен интернет, чтобы
 * выключить цели» without the server) until `dismiss`ed or tried again.
 */
function useTurnOff() {
  const { t } = useTranslation();
  const { turn } = useGoalsSwitch();
  const [asking, setAsking] = useState(false);
  const [shown, setShown] = useState(false);
  const turnOff = useCallback(() => turn(false), [turn]);
  const { run, failure } = useAutoSaveAction({
    name: TURN_OFF,
    save: turnOff,
    offlineMessage: t('goals.turnOff.needsInternet'),
  });
  return {
    asking,
    setAsking,
    ask: useCallback(() => {
      setAsking(true);
    }, []),
    run: useCallback(() => {
      setShown(true);
      run();
    }, [run]),
    failure: shown ? failure?.message : undefined,
    dismiss: useCallback(() => {
      setShown(false);
    }, []),
  };
}

/** «Оценивайте сферы жизни…» and «Включить»: turns the switch on (online only), then the hub shows. */
function TurnOnOffer() {
  const { t } = useTranslation();
  const { turn } = useGoalsSwitch();
  const turnOn = useCallback(() => turn(true), [turn]);
  const { run, failure, busy } = useAutoSaveAction({
    name: TURN_ON,
    save: turnOn,
    offlineMessage: t('goals.needsInternet'),
  });
  return (
    <EmptyState
      icon="target"
      action={
        <Button variant="primary" disabled={busy} onClick={run}>
          {t('goals.offer.turnOn')}
        </Button>
      }
      {...(failure !== undefined && { error: failure.message })}
    >
      {t('goals.offer.text')}
    </EmptyState>
  );
}
