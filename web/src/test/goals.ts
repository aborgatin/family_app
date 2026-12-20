import { http, HttpResponse } from 'msw';
import { nameBasedId } from '@/shared/sync';
import { anna } from './fixtures';
import { server } from './server';
import { syncServer } from './syncServer';

/*
 * The «Цели и сферы» fakes (spec #151): the Member's `goals_profile` row (the Goals switch),
 * their `life_area`, `area_rating`, `goal`, `habit`, `check_in` and `monthly_review` rows, a Goal's Goal list (a
 * `list` row), and `PUT /api/goals/switch`, which writes them on the fake sync server as the real
 * one does.
 */

/** Anna's `goals_profile` row as the pull sends it (only the Member's own ever arrives). */
export function goalsProfileRow(enabled: boolean, areasSeeded = enabled) {
  return { id: '90a15000-0000-4000-8000-000000000001', memberId: anna.id, enabled, areasSeeded };
}

/** The starter Life areas the server creates the first time the switch goes on, in order. */
export const STARTER_AREAS = [
  'Здоровье и спорт',
  'Семья и дети',
  'Отношения',
  'Работа',
  'Деньги',
  'Развитие',
  'Друзья',
  'Отдых и хобби',
  'Дом',
] as const;

/** Anna's Life area number `n` (1–99), at position `n` unless given, without an Anchor. */
export function lifeAreaRow(
  n: number,
  name: string,
  more: { position?: number; anchor?: string | null } = {},
) {
  return {
    id: `1a7e0000-0000-4000-8000-0000000000${String(n).padStart(2, '0')}`,
    memberId: anna.id,
    name,
    anchor: more.anchor ?? null,
    position: more.position ?? n,
  };
}

/**
 * Anna's Area rating: `value` for the Life area `area` in `month` (`YYYY-MM`), with the id every
 * device gives it (its UUID v5, sync.md).
 */
export function areaRatingRow(area: { id: string }, month: string, value: number) {
  return {
    id: nameBasedId(area.id, month),
    memberId: anna.id,
    lifeAreaId: area.id,
    month,
    value,
  };
}

/**
 * Anna's Goal number `n` (1–99) for `year`, as the pull sends it: ACTIVE, measured by nothing
 * (None), in no Life area, created at `n` minutes past midnight on New Year's Day 2026, unless
 * `more` says otherwise.
 */
export function goalRow(n: number, name: string, year: number, more: Record<string, unknown> = {}) {
  return {
    id: `90a10000-0000-4000-8000-0000000000${String(n).padStart(2, '0')}`,
    memberId: anna.id,
    year,
    name,
    why: null,
    lifeAreaId: null,
    status: 'ACTIVE',
    achievedOn: null,
    progressKind: 'NONE',
    habitId: null as string | null,
    start: null,
    target: null,
    current: null,
    unit: null,
    createdAt: new Date(Date.UTC(2026, 0, 1, 0, n)).toISOString(),
    ...more,
  };
}

/** `goalRow` measured by a Number: from `start` towards `target`, now at `current`. */
export function numberGoalRow(
  n: number,
  name: string,
  year: number,
  numbers: { start: number; target: number; current: number; unit?: string },
  more: Record<string, unknown> = {},
) {
  return goalRow(n, name, year, {
    progressKind: 'NUMBER',
    ...numbers,
    unit: numbers.unit ?? null,
    ...more,
  });
}

/** `goalRow` counted from a Habit: the Check-ins of `habit` in its year, `target` of them. */
export function habitGoalRow(
  n: number,
  name: string,
  year: number,
  habit: { id: string },
  target: number,
  more: Record<string, unknown> = {},
) {
  return goalRow(n, name, year, { progressKind: 'FROM_HABIT', habitId: habit.id, target, ...more });
}

/**
 * The Goal list of `goal` (Anna's), number `n` (1–99), as the pull sends it: a Private Todo list
 * with the name the app gives it, its steps not hidden.
 */
export function goalListRow(n: number, goal: { id: string }) {
  return {
    id: `90a11150-0000-4000-8000-0000000000${String(n).padStart(2, '0')}`,
    name: 'Задачи',
    kind: 'TODO',
    visibility: 'PRIVATE',
    unnamedCategoryPosition: 0,
    ownerId: anna.id,
    childId: null,
    goalId: goal.id,
    createdAt: '2026-01-01T00:00:00Z',
    doneHiddenAt: null as string | null,
    keepBoughtInPlace: false,
  };
}

/**
 * Anna's Habit number `n` (1–99), as the pull sends it: once a day, in no Life area, not stopped,
 * created on 1 November 2026, unless `more` says otherwise.
 */
export function habitRow(n: number, name: string, more: Record<string, unknown> = {}) {
  return {
    id: `4ab10000-0000-4000-8000-0000000000${String(n).padStart(2, '0')}`,
    memberId: anna.id,
    name,
    lifeAreaId: null as string | null,
    period: 'DAY',
    timesPerPeriod: 1,
    stopped: false,
    stoppedPeriods: [] as { from: string; to: string | null }[],
    createdOn: '2026-11-01',
    createdAt: '2026-11-01T09:00:00Z',
    ...more,
  };
}

/** Anna's Check-in of `habit` on `day` (`YYYY-MM-DD`), with the id every device gives it. */
export function checkInRow(habit: { id: string }, day: string) {
  return { id: nameBasedId(habit.id, day), memberId: anna.id, habitId: habit.id, day };
}

/**
 * Anna's Monthly review of `month` (`YYYY-MM`) with these answers (none unless given), with the id
 * every device gives it (the UUID v5 of the month in her id, sync.md).
 */
export function monthlyReviewRow(
  month: string,
  answers: { worked?: string; didnt?: string; focus?: string } = {},
) {
  return {
    id: nameBasedId(anna.id, month),
    memberId: anna.id,
    month,
    worked: answers.worked ?? null,
    didnt: answers.didnt ?? null,
    focus: answers.focus ?? null,
  };
}

/**
 * `PUT /api/goals/switch` answering like the server: the first time on creates the profile and the
 * starter Life areas, later calls switch it (creating no second set), off with no profile creates
 * nothing. `received` lists the bodies.
 */
export function goalsSwitchServer() {
  const received: unknown[] = [];
  server.use(
    http.put('/api/goals/switch', async ({ request }) => {
      const body = (await request.json()) as { enabled: boolean };
      received.push(body);
      const row = goalsProfileRow(body.enabled);
      const stored = syncServer.row('goals_profile', row.id);
      if (stored !== undefined) {
        syncServer.change('goals_profile', row.id, { enabled: body.enabled });
      } else if (body.enabled) {
        syncServer.seed('goals_profile', [row]);
      }
      if (body.enabled && stored?.areasSeeded !== true) {
        syncServer.seed(
          'life_area',
          STARTER_AREAS.map((name, index) => lifeAreaRow(index + 1, name)),
        );
        syncServer.change('goals_profile', row.id, { areasSeeded: true });
      }
      return HttpResponse.json({ enabled: body.enabled });
    }),
  );
  return { received };
}
