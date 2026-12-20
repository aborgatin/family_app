import { useTranslation } from 'react-i18next';
import type { PageBack } from '@/shared/ui';
import { goalPath } from './goalsPaths';
import { useGoals } from './useGoals';

/**
 * Where a Goal list's screens go back to (the app gives it to lists): the Goal page of `goalId`,
 * titled with the Goal's name («Цель» until it is read); `undefined` for no Goal.
 */
export function useGoalHome(goalId: string | undefined): PageBack | undefined {
  const { t } = useTranslation();
  const { load } = useGoals();
  if (goalId === undefined) return undefined;
  const goal = load.status === 'ready' ? load.value.find(({ id }) => id === goalId) : undefined;
  return { to: goalPath(goalId), title: goal?.name ?? t('goals.goal.pageTitle') };
}
