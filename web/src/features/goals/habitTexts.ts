import type { TFunction } from 'i18next';
import { localDay, longDay } from '@/shared/dates';
import type { HabitWeekDay } from '@/shared/ui';
import { checkInsThisPeriod, streak, weekOf } from './habitRules';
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
