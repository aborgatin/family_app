import { generatePath } from 'react-router';

/** The hub «Цели и сферы». */
export const GOALS_PATH = '/goals';

/** The Habits «Привычки», from «Все привычки» on the hub. */
export const GOALS_HABITS_PATH = '/goals/habits';

/** The Life area editor «Сферы», from «⋯» on the hub. */
export const GOALS_AREAS_PATH = '/goals/areas';

/** The archive «Итоги», from «⋯» → «Все итоги» on the hub. */
export const GOALS_REVIEWS_PATH = '/goals/reviews';

/** The route of a Monthly review «Итоги: ноябрь 2026». */
export const GOALS_REVIEW_PATH = '/goals/reviews/:month';

/** The Monthly review of `month` (`YYYY-MM`). */
export function reviewPath(month: string): string {
  return generatePath(GOALS_REVIEW_PATH, { month });
}

/** The route of a Goal's page. */
export const GOAL_PATH = '/goals/:goalId';

/** The page of the Goal `goalId`. */
export function goalPath(goalId: string): string {
  return generatePath(GOAL_PATH, { goalId });
}
