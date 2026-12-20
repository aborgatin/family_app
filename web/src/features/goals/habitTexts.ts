import type { TFunction } from 'i18next';
import { localDay, longDay } from '@/shared/dates';
import type { HabitWeekDay } from '@/shared/ui';
import { checkInsIn } from './goalRules';
import { checkInsThisPeriod, streak, weekOf } from './habitRules';
import { isFromHabitGoal, type Goal } from './useGoals';
import type { Habit } from './useHabits';

/** «Серия: 5 дней» / «Серия: 4 недели» / «Серия: 2 месяца» (U17). */
export function streakText(t: TFunction, habit: Habit, days: readonly string[], today: string) {
  const count = streak(habit, days, today);
  switch (habit.period) {
    case 'DAY':
      return t('goals.habits.streakDays', { count });
    case 'WEEK':
      return t('goals.habits.streakWeeks', { count });
    case 'MONTH':
      return t('goals.habits.streakMonths', { count });
  }
}

/**
 * «1 из 2 на этой неделе» / «3 из 8 в этом месяце» for a weekly or monthly Habit; nothing for a
 * daily one, whose toggle says it all.
 */
export function thisPeriodText(
  t: TFunction,
  habit: Habit,
  days: readonly string[],
  today: string,
): string | undefined {
  if (habit.period === 'DAY') return undefined;
  const values = { done: checkInsThisPeriod(habit, days, today), times: habit.timesPerPeriod };
  return habit.period === 'WEEK'
    ? t('goals.habits.thisWeek', values)
    : t('goals.habits.thisMonth', values);
}

/** «2 раза в неделю», «8 раз в месяц»: a «Сколько раз» choice. */
export function timesText(t: TFunction, period: 'WEEK' | 'MONTH', count: number): string {
  return period === 'WEEK'
    ? t('goals.habits.timesPerWeek', { count })
    : t('goals.habits.timesPerMonth', { count });
}

/** The days of the week grid around `today`: checked when in `days`, after `today` disabled. */
export function weekGridDays(t: TFunction, days: readonly string[], today: string): HabitWeekDay[] {
  const now = localDay(today);
  return weekOf(today).map((day) => {
    const date = localDay(day);
    return {
      day,
      weekday: new Intl.DateTimeFormat('ru', { weekday: 'short' }).format(date),
      date: String(date.getDate()),
      name: t('goals.habits.dayName', {
        weekday: new Intl.DateTimeFormat('ru', { weekday: 'long' }).format(date),
        day: longDay(date, now),
      }),
      checked: days.includes(day),
      disabled: day > today,
    };
  });
}

/** «Полумарафон», «Бег 2027»: the Goals' names as a Russian list, as the ActionSheet names them. */
const GOAL_NAMES = new Intl.ListFormat('ru', { type: 'conjunction', style: 'narrow' });

/**
 * What deleting `habit` does, under «Удалить «Бег»?»: «Отметки удалятся.», then what becomes of
 * the `goals` counting it (`days`: its Check-ins), of every year: one keeps its Check-ins of its
 * year («Цель «Полумарафон» сохранит 34 отметки…»), several keep what they counted («Цели
 * «Полумарафон», «Бег 2027» сохранят набранное…»), each counted by hand from then on.
 */
export function deleteHabitText(
  t: TFunction,
  habit: Habit,
  goals: readonly Goal[],
  days: readonly string[],
): string {
  const counting = goals.filter((goal) => isFromHabitGoal(goal) && goal.habitId === habit.id);
  const [only] = counting;
  if (only === undefined) return t('goals.habits.deleteCheckIns');
  if (counting.length === 1) {
    return t('goals.habits.deleteKeepsCheckIns', {
      goal: only.name,
      count: checkInsIn(only.year, days),
    });
  }
  return t('goals.habits.deleteKeepsCounted', {
    goals: GOAL_NAMES.format(counting.map((goal) => t('goals.habits.quoted', { name: goal.name }))),
  });
}
