import { useTranslation } from 'react-i18next';
import { ItemsSection } from './ItemsSection';
import { useGoalLists } from './useGoalLists';

interface GoalListSectionProps {
  goalId: string;
}

/**
 * A Goal's steps on its Goal page: its Goal list's Items as on a Todo list's screen
 * (`ItemsSection`), the open ones under «Задачи» ending with «+ Добавить», the Done ones under
 * «Выполнено». Each opens on the item screen. Nothing until the Lists are read, nor for a Goal
 * without a Goal list. Data only through `useGoalLists()` and `useItems()`.
 */
export function GoalListSection({ goalId }: GoalListSectionProps) {
  const { t } = useTranslation();
  const list = useGoalLists()?.get(goalId);
  if (list === undefined) return null;
  return <ItemsSection list={list} newItemLabel={t('lists.goalList.add')} />;
}
