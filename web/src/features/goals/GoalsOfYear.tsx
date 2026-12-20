import { useState } from 'react';
import { useTranslation } from 'react-i18next';
import {
  GoalProgressBar,
  GroupedSection,
  ListRow,
  LoadingRow,
  SelectRow,
  TitledSections,
} from '@/shared/ui';
import { shownLifeAreaId } from './goalLifeArea';
import { goalPath } from './goalsPaths';
import { hubYear, hubYears, newGoalYear } from './goalRules';
import { percentText, progressBar, progressOf } from './goalTexts';
import { NewGoalSheet } from './NewGoalSheet';
import { useGoalCounts, type GoalCounts } from './useGoalCounts';
import { GOAL_STATUSES, newGoalId, useGoals, type Goal } from './useGoals';
import { useHabits } from './useHabits';
import { useLifeAreas, type LifeArea } from './useLifeAreas';

/** A Life area's Goals of the year, or those in none (`area` undefined: «Без сферы»). */
interface GoalGroup {
  area?: LifeArea;
  goals: Goal[];
}

/**
 * The year's Goals by Life area: the Life areas in their order, «Без сферы» last (a Goal whose
 * Life area is gone is in none), a Life area without Goals that year left out; within one,
 * active, paused, achieved, then dropped, each by creation (`goals` comes in that order).
 */
function groupsOf(goals: readonly Goal[], areas: readonly LifeArea[], year: number): GoalGroup[] {
  const ofYear = goals
    .filter((goal) => goal.year === year)
    .sort((a, b) => GOAL_STATUSES.indexOf(a.status) - GOAL_STATUSES.indexOf(b.status));
  const groups: GoalGroup[] = areas.map((area) => ({
    area,
    goals: ofYear.filter((goal) => goal.lifeAreaId === area.id),
  }));
  groups.push({ goals: ofYear.filter((goal) => shownLifeAreaId(goal, areas) === null) });
  return groups.filter((group) => group.goals.length > 0);
}

/**
 * The hub's «Цели <год>»: the year switcher «Год» (`hubYears`), on the year by default
 * (`hubYear`) until another is chosen; the year's Goals by Life area, each a row with its name,
 * the progress bar and its percentage (or its status, for a Goal without progress), to its page;
 * then «+ Новая цель», for the year shown when it takes new Goals, otherwise this year.
 */
export function GoalsOfYear() {
  const { t } = useTranslation();
  const goals = useGoals();
  const areas = useLifeAreas().load;
  const countsOf = useGoalCounts();
  const habits = useHabits().load;
  // The id of the Goal being added, made once when the sheet opens (S3).
  const [addingId, setAddingId] = useState<string>();
  const [chosenYear, setChosenYear] = useState<number>();

  if (goals.load.status !== 'ready' || areas.status !== 'ready') {
    return (
      <TitledSections title={t('goals.goal.title', { year: new Date().getFullYear() })}>
        <GroupedSection>
          <LoadingRow />
        </GroupedSection>
      </TitledSections>
    );
  }

  const today = new Date();
  const years = new Set(goals.load.value.map((goal) => goal.year));
  const year = chosenYear ?? hubYear(today, years);
  const groups = groupsOf(goals.load.value, areas.value, year);

  return (
    <TitledSections title={t('goals.goal.title', { year })}>
      {addingId !== undefined && (
        <NewGoalSheet
          key={addingId}
          id={addingId}
          year={newGoalYear(year, today)}
          areas={areas.value}
          habits={habits.status === 'ready' ? habits.value : []}
          create={goals.create}
          onClose={() => {
            setAddingId(undefined);
          }}
        />
      )}
      <GroupedSection>
        <SelectRow
          label={t('goals.yearSwitcher')}
          name="year"
          options={hubYears(today, years).map((value) => ({
            value: String(value),
            label: String(value),
          }))}
          value={String(year)}
          onChange={(value) => {
            setChosenYear(Number(value));
          }}
        />
      </GroupedSection>
      {groups.map((group) => (
        <GroupedSection
          key={group.area?.id ?? 'none'}
          header={group.area?.name ?? t('goals.goal.noArea')}
        >
          {group.goals.map((goal) => (
            <GoalRow key={goal.id} goal={goal} today={today} counts={countsOf(goal)} />
          ))}
        </GroupedSection>
      ))}
      <GroupedSection messages={[groups.length === 0 && { text: t('goals.goal.none') }]}>
        <ListRow
          accent
          title={t('goals.goal.add')}
          onClick={() => {
            setAddingId(newGoalId());
          }}
        />
      </GroupedSection>
    </TitledSections>
  );
}

function GoalRow({ goal, today, counts }: { goal: Goal; today: Date; counts: GoalCounts }) {
  const { t } = useTranslation();
  const progress = progressOf(goal, counts);
  return (
    <ListRow
      to={goalPath(goal.id)}
      title={goal.name}
      subtitle={<GoalProgressBar {...progressBar(t, goal, today, counts)} />}
      value={
        progress === undefined ? t(`goals.goal.statuses.${goal.status}`) : percentText(t, progress)
      }
    />
  );
}
