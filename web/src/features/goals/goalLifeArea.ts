import type { TFunction } from 'i18next';
import type { Goal } from './useGoals';
import type { LifeArea } from './useLifeAreas';

/** The «Сфера» choice that is no Life area: «Без сферы». */
export const NO_AREA = '';

/** The «Сфера» choices of a Goal: «Без сферы», then the Member's Life areas in order. */
export function lifeAreaOptions(t: TFunction, areas: readonly LifeArea[]) {
  return [
    { value: NO_AREA, label: t('goals.goal.noArea') },
    ...areas.map((area) => ({ value: area.id, label: area.name })),
  ];
}

/**
 * The Goal's Life area as this device shows it: `null` («Без сферы») for none, and for one deleted
 * here before the server's copy of the Goal, with its `lifeAreaId` cleared, arrives.
 */
export function shownLifeAreaId(goal: Goal, areas: readonly LifeArea[]): string | null {
  return areas.some((area) => area.id === goal.lifeAreaId) ? goal.lifeAreaId : null;
}
