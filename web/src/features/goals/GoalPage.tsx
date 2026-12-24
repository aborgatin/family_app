import { useCallback, useRef, useState, type ReactNode } from 'react';
import { useTranslation } from 'react-i18next';
import { Navigate, useNavigate, useParams } from 'react-router';
import { GoalListSection, useGoalListMenuItems, useOpenedFromHomeBack } from '@/features/lists';
import { formatNumber } from '@/shared/numbers';
import {
  autoSaveMessages,
  ConfirmRow,
  EmptyState,
  GoalProgressBar,
  GroupedSection,
  InputRow,
  ListRow,
  NavMenu,
  Page,
  Sections,
  SelectRow,
  TextAreaRow,
  useAutoSaveChoice,
  useAutoSaveText,
} from '@/shared/ui';
import { lifeAreaOptions, NO_AREA, shownLifeAreaId } from './goalLifeArea';
import { canCarryOver } from './goalRules';
import { goalPath, GOALS_PATH } from './goalsPaths';
import {
  checkInsText,
  numbersText,
  percentText,
  progressBar,
  progressOf,
  stepsText,
} from './goalTexts';
import { useCarryOver } from './useCarryOver';
import { useGoalCounts, type GoalCounts } from './useGoalCounts';
import { GOAL_STATUSES, isNumberGoal, useGoals, type Goal, type NumberGoal } from './useGoals';
import { useGoalsSwitch } from './useGoalsSwitch';
import { useLifeAreas, type LifeArea } from './useLifeAreas';

interface GoalPageProps {
  /** Path of Home, where the screen goes while the Goals switch is off. */
  homePath: string;
}

type Goals = ReturnType<typeof useGoals>;

/**
 * A Goal's page (`/goals/:goalId`), back to the hub, or to Home («Семья») when opened from a pinned
 * Goal list in «Закреплённые» (`useOpenedFromHomeBack`): titled with its name; «Название», «Зачем»,
 * «Сфера» and «Статус», auto-saved; «Прогресс»: a Number Goal's «34 из 80 км» (or «85,5 → 80 кг»
 * counting down) with its percentage and «Текущее значение», a By tasks Goal's «3 из 8 задач» with
 * its percentage, the progress bar with the year marker (alone for a Goal without progress) and,
 * once at 100 % or more, «Отметить достигнутой»; the Goal's steps «Задачи» (its Goal list,
 * `GoalListSection`); and «Удалить» after «Удалить «Бег»?», saying «Вместе с ней удалятся 5 задач.»
 * when it has steps; before it, «Перенести в 2027» while `canCarryOver`, which opens the new Goal's
 * page. Its «⋯», while it has a Goal list, pins that list to Home or unpins it (spec #13). A past
 * year's Goal stays editable. An unknown Goal, or one deleted while the screen is open, says so.
 * Not reachable while the Goals switch is off.
 */
export function GoalPage({ homePath }: GoalPageProps) {
  const { t } = useTranslation();
  const { enabled } = useGoalsSwitch();
  const { goalId } = useParams();
  const goals = useGoals();
  const menuItems = useGoalListMenuItems(goalId);
  const areas = useLifeAreas().load;
  const countsOf = useGoalCounts();
  const carryOver = useCarryOver();
  // Set on the first tap of «Перенести», so a second one before the new Goal's page opens copies
  // nothing more (the ref at once, the state for the row's look).
  const carrying = useRef(false);
  const [carryingOver, setCarryingOver] = useState(false);
  const navigate = useNavigate();
  // Opened from a pinned Goal list in «Закреплённые», it goes back to Home like a List.
  const back = useOpenedFromHomeBack(homePath) ?? { to: GOALS_PATH, title: t('goals.title') };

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

  const counts = countsOf(goal);
  const { steps } = counts;
  return (
    <Page
      title={goal.name}
      back={back}
      actions={
        menuItems.length === 0 ? undefined : <NavMenu label={t('ui.more')} items={menuItems} />
      }
    >
      <Sections>
        <GoalFields key={goal.id} goal={goal} areas={areas.value} goals={goals} />
        <ProgressSection goal={goal} goals={goals} counts={counts} />
        <GoalListSection goalId={goal.id} />
        <GroupedSection>
          {canCarryOver(goal.year, new Date()) && (
            <ListRow
              accent
              title={t('goals.goal.carryOver', { year: goal.year + 1 })}
              busy={carryingOver}
              disabled={carryingOver}
              onClick={() => {
                if (carrying.current) return;
                carrying.current = true;
                setCarryingOver(true);
                void carryOver(goal)
                  .then((id) => navigate(goalPath(id)))
                  .finally(() => {
                    carrying.current = false;
                    setCarryingOver(false);
                  });
              }}
            />
          )}
          <ConfirmRow
            title={t('goals.goal.delete')}
            confirm={{
              title: t('goals.goal.confirmDelete', { name: goal.name }),
              ...(steps.all > 0 && {
                message: t('goals.goal.deleteSteps', { count: steps.all }),
              }),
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
  const { rename, setWhy, moveTo, setStatus } = goals;
  const name = useAutoSaveText({
    name: 'name',
    saved: goal.name,
    save: useCallback((value: string) => rename(goal, value), [goal, rename]),
    required: true,
  });
  const why = useAutoSaveText({
    name: 'why',
    saved: goal.why ?? '',
    save: useCallback((value: string) => setWhy(goal, value), [goal, setWhy]),
  });
  const areaId = shownLifeAreaId(goal, areas);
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
        options={lifeAreaOptions(t, areas)}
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
 * достигнутой»; a From habit Goal's Check-ins of its Habit («34 из 100 отметок · Бег») and a By
 * tasks Goal's steps Done, each with its percentage, bar and «Отметить достигнутой»; a Goal
 * without progress only the bar, for the year marker.
 */
function ProgressSection({
  goal,
  goals,
  counts,
}: {
  goal: Goal;
  goals: Goals;
  counts: GoalCounts;
}) {
  const { t } = useTranslation();
  const bar = <GoalProgressBar row {...progressBar(t, goal, new Date(), counts)} />;
  if (isNumberGoal(goal)) return <NumberProgress goal={goal} goals={goals} bar={bar} />;
  const counted =
    checkInsText(t, goal, counts) ??
    (goal.progressKind === 'BY_TASKS' ? stepsText(t, counts.steps) : undefined);
  if (counted !== undefined) {
    const progress = progressOf(goal, counts) ?? 0;
    return (
      <GroupedSection header={t('goals.goal.progress')}>
        <ListRow title={counted} value={percentText(t, progress)} />
        {bar}
        <MarkAchieved goal={goal} goals={goals} progress={progress} />
      </GroupedSection>
    );
  }
  return <GroupedSection header={t('goals.goal.progress')}>{bar}</GroupedSection>;
}

/** «Отметить достигнутой», once at 100 % or more while not ACHIEVED. */
function MarkAchieved({ goal, goals, progress }: { goal: Goal; goals: Goals; progress: number }) {
  const { t } = useTranslation();
  if (progress < 100 || goal.status === 'ACHIEVED') return null;
  return (
    <ListRow
      accent
      title={t('goals.goal.markAchieved')}
      onClick={() => void goals.setStatus(goal, 'ACHIEVED')}
    />
  );
}

function NumberProgress({ goal, goals, bar }: { goal: NumberGoal; goals: Goals; bar: ReactNode }) {
  const { t } = useTranslation();
  const { setCurrent } = goals;
  const progress = progressOf(goal) ?? 0;
  const current = useAutoSaveText({
    name: 'current',
    saved: formatNumber(goal.current),
    save: useCallback(
      async (text: string) => formatNumber(await setCurrent(goal, text)),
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
      <MarkAchieved goal={goal} goals={goals} progress={progress} />
    </GroupedSection>
  );
}
