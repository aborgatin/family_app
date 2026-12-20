import type { TFunction } from 'i18next';
import type { GoalSteps } from '@/features/lists';
import { numberProgress, stepsProgress, yearMarker } from './goalRules';
import { isNumberGoal, type Goal } from './useGoals';

const NUMBER = new Intl.NumberFormat('ru', { maximumFractionDigits: 3 });

/** A Goal's number as the Member reads and types it: a decimal comma («85,5»). */
export function formatNumber(value: number): string {
  return NUMBER.format(value);
}

/** A percentage, rounded down so «100 %» means it is reached: «42 %». */
export function percentText(t: TFunction, value: number): string {
  return t('goals.goal.percent', { value: Math.floor(value) });
}

/** A Goal without steps, or before they are read: 0 of 0. */
export const NO_STEPS: GoalSteps = { done: 0, all: 0 };

/**
 * A Goal's progress in percent: a NUMBER Goal's by its numbers, a BY_TASKS Goal's by its `steps`
 * (none counted yet: 0); `undefined` for a Goal without progress.
 */
export function progressOf(goal: Goal, steps?: GoalSteps): number | undefined {
  if (isNumberGoal(goal)) return numberProgress(goal);
  if (goal.progressKind === 'BY_TASKS') return stepsProgress(steps ?? NO_STEPS);
  return undefined;
}

/** A BY_TASKS Goal's steps: «3 из 8 задач». */
export function stepsText(t: TFunction, steps: GoalSteps): string {
  return t('goals.goal.stepsDone', { done: steps.done, count: steps.all });
}

/** «34 из 80 км», or «85,5 → 80 кг» for a Goal counting down. */
export function numbersText(t: TFunction, goal: Goal): string | undefined {
  if (!isNumberGoal(goal)) return undefined;
  const values = { current: formatNumber(goal.current), target: formatNumber(goal.target) };
  const numbers = t(goal.target < goal.start ? 'goals.goal.downTo' : 'goals.goal.upTo', values);
  return goal.unit === null ? numbers : t('goals.goal.withUnit', { numbers, unit: goal.unit });
}

/**
 * The progress bar's props for `goal` on `today` (a BY_TASKS Goal's with its `steps`): its
 * progress, the year marker and what assistive technology reads («42 %, прошло 44 % года»).
 */
export function progressBar(t: TFunction, goal: Goal, today: Date, steps?: GoalSteps) {
  const progress = progressOf(goal, steps);
  const marker = yearMarker(goal.year, today);
  const year = t('goals.goal.yearPassed', { value: Math.floor(marker) });
  return {
    label: goal.name,
    ...(progress !== undefined && { progress }),
    yearMarker: marker,
    valueText:
      progress === undefined
        ? year
        : t('goals.goal.progressAndYear', { progress: percentText(t, progress), year }),
  };
}
