import { useCallback, type ReactNode } from 'react';
import { useTranslation } from 'react-i18next';
import { Navigate, useNavigate, useParams } from 'react-router';
import { ApiError } from '@/shared/api';
import {
  autoSaveMessages,
  ConfirmRow,
  EmptyState,
  GoalProgressBar,
  GroupedSection,
  InputRow,
  ListRow,
  Page,
  Sections,
  SelectRow,
  TextAreaRow,
  useAutoSaveChoice,
  useAutoSaveText,
} from '@/shared/ui';
import { GOALS_PATH } from './goalsPaths';
import { parseDecimal } from './goalRules';
import { formatNumber, numbersText, percentText, progressBar, progressOf } from './goalTexts';
import { GOAL_STATUSES, isNumberGoal, useGoals, type Goal, type NumberGoal } from './useGoals';
import { useGoalsSwitch } from './useGoalsSwitch';
import { useLifeAreas, type LifeArea } from './useLifeAreas';

interface GoalPageProps {
  /** Path of Home, where the screen goes while the Goals switch is off. */
  homePath: string;
}

type Goals = ReturnType<typeof useGoals>;

/**
 * A Goal's page (`/goals/:goalId`), back to the hub: titled with its name; «Название», «Зачем»,
 * «Сфера» and «Статус», auto-saved; «Прогресс»: a Number Goal's «34 из 80 км» (or «85,5 → 80 кг»
 * counting down) with its percentage, the progress bar with the year marker (alone for a Goal
 * without progress), «Текущее значение» and, once at 100 % or more, «Отметить достигнутой»; and
 * «Удалить цель» after «Удалить «Бег»?». A past year's Goal stays editable. An unknown Goal, or
 * one deleted while the screen is open, says so. Not reachable while the Goals switch is off.
 */
export function GoalPage({ homePath }: GoalPageProps) {
  const { t } = useTranslation();
  const { enabled } = useGoalsSwitch();
  const { goalId } = useParams();
  const goals = useGoals();
  const areas = useLifeAreas().load;
  const navigate = useNavigate();
  const back = { to: GOALS_PATH, title: t('goals.title') };

  if (enabled === false) return <Navigate to={homePath} replace />;
  const goal =
    goals.load.status === 'ready' ? goals.load.value.find(({ id }) => id === goalId) : undefined;
  if (goal === undefined || areas.status !== 'ready') {
    return (
      <Page title={t('goals.goal.pageTitle')} back={back}>
        <EmptyState role="status">
          {goals.load.status === 'ready' ? t('goals.goal.notFound') : t('common.loading')}
        </EmptyState>
      </Page>
    );
  }

  return (
    <Page title={goal.name} back={back}>
      <Sections>
        <GoalFields key={goal.id} goal={goal} areas={areas.value} goals={goals} />
        <ProgressSection goal={goal} goals={goals} />
        <GroupedSection>
          <ConfirmRow
            title={t('goals.goal.delete')}
            confirm={{
              title: t('goals.goal.confirmDelete', { name: goal.name }),
              action: t('ui.delete'),
            }}
            onConfirm={() => {
              // Leave first: the Goal is gone from the local store as soon as it is deleted.
              void navigate(back.to, { replace: true });
              void goals.remove(goal);
            }}
          />
        </GroupedSection>
      </Sections>
    </Page>
  );
}

/** The «Сфера» choice that is no Life area. */
const NO_AREA = '';

/** «Название» (required), «Зачем», «Сфера» and «Статус», each saved on its own. */
function GoalFields({
  goal,
  areas,
  goals,
}: {
  goal: Goal;
  areas: readonly LifeArea[];
  goals: Goals;
}) {
  const { t } = useTranslation();
  const { rename, explain, moveTo, setStatus } = goals;
  const name = useAutoSaveText({
    name: 'name',
    saved: goal.name,
    save: useCallback((value: string) => rename(goal, value), [goal, rename]),
    required: true,
  });
  const why = useAutoSaveText({
    name: 'why',
    saved: goal.why ?? '',
    save: useCallback((value: string) => explain(goal, value), [goal, explain]),
  });
  // A Life area deleted here, before the server's copy of the Goal arrives, is none.
  const areaId = areas.some((area) => area.id === goal.lifeAreaId) ? goal.lifeAreaId : null;
  const area = useAutoSaveChoice({
    name: 'lifeAreaId',
    saved: areaId ?? NO_AREA,
    save: useCallback(
      async (value: string) => (await moveTo(goal, value === NO_AREA ? null : value)) ?? NO_AREA,
      [goal, moveTo],
    ),
  });
  const status = useAutoSaveChoice({
    name: 'status',
    saved: goal.status,
    save: useCallback((value: Goal['status']) => setStatus(goal, value), [goal, setStatus]),
  });
  return (
    <GroupedSection
      messages={autoSaveMessages([name.failure, why.failure, area.failure, status.failure])}
    >
      <InputRow label={t('goals.goal.name')} autoComplete="off" {...name.input} />
      <TextAreaRow label={t('goals.goal.why')} {...why.input} />
      <SelectRow
        label={t('goals.goal.area')}
        options={[
          { value: NO_AREA, label: t('goals.goal.noArea') },
          ...areas.map((a) => ({ value: a.id, label: a.name })),
        ]}
        {...area.control}
      />
      <SelectRow
        label={t('goals.goal.status')}
        options={GOAL_STATUSES.map((value) => ({
          value,
          label: t(`goals.goal.statuses.${value}`),
        }))}
        {...status.control}
      />
    </GroupedSection>
  );
}

/**
 * «Прогресс»: a Number Goal's numbers, percentage, bar, «Текущее значение» and «Отметить
 * достигнутой»; a Goal without progress only the bar, for the year marker.
 */
function ProgressSection({ goal, goals }: { goal: Goal; goals: Goals }) {
  const { t } = useTranslation();
  const bar = <GoalProgressBar row {...progressBar(t, goal, new Date())} />;
  if (!isNumberGoal(goal)) {
    return <GroupedSection header={t('goals.goal.progress')}>{bar}</GroupedSection>;
  }
  return <NumberProgress goal={goal} goals={goals} bar={bar} />;
}

function NumberProgress({ goal, goals, bar }: { goal: NumberGoal; goals: Goals; bar: ReactNode }) {
  const { t } = useTranslation();
  const { setCurrent, setStatus } = goals;
  const progress = progressOf(goal) ?? 0;
  const current = useAutoSaveText({
    name: 'current',
    saved: formatNumber(goal.current),
    save: useCallback(
      async (text: string) => {
        const value = parseDecimal(text);
        if (value === undefined) {
          throw new ApiError(400, 'validation.failed', {
            errors: [{ field: 'current', code: 'value.invalid' }],
          });
        }
        return formatNumber(await setCurrent(goal, value));
      },
      [goal, setCurrent],
    ),
    required: true,
  });
  return (
    <GroupedSection
      header={t('goals.goal.progress')}
      messages={autoSaveMessages([current.failure])}
    >
      <ListRow title={numbersText(t, goal)} value={percentText(t, progress)} />
      {bar}
      <InputRow
        label={t('goals.goal.current')}
        inputMode="decimal"
        autoComplete="off"
        {...current.input}
      />
      {progress >= 100 && goal.status !== 'ACHIEVED' && (
        <ListRow
          accent
          title={t('goals.goal.markAchieved')}
          onClick={() => void setStatus(goal, 'ACHIEVED')}
        />
      )}
    </GroupedSection>
  );
}
