import { useTranslation } from 'react-i18next';
import { dayOf } from '@/shared/dates';
import { DoneToggle, GroupedSection, ListRow, LoadingRow } from '@/shared/ui';
import { GOALS_HABITS_PATH } from './goalsPaths';
import { thisPeriodText } from './habitTexts';
import { useCheckIns } from './useCheckIns';
import { useHabits } from './useHabits';

/**
 * The hub's «Привычки сегодня»: a row per active Habit, by creation, with a toggle that checks it
 * in today (a second tap unchecks it, without asking) and, for a weekly or monthly Habit, «1 из 2
 * на этой неделе» / «3 из 8 в этом месяце»; then «Все привычки».
 */
export function HabitsToday() {
  const { t } = useTranslation();
  const habits = useHabits().load;
  const { load: checkIns, daysByHabit, checkIn } = useCheckIns();
  const ready = habits.status === 'ready' && checkIns.status === 'ready';
  const active = habits.status === 'ready' ? habits.value.filter((habit) => !habit.stopped) : [];
  const today = dayOf(new Date());

  return (
    <GroupedSection
      header={t('goals.habits.today')}
      messages={[ready && active.length === 0 && { text: t('goals.habits.none') }]}
    >
      {!ready ? (
        <LoadingRow />
      ) : (
        active.map((habit) => {
          const days = daysByHabit.get(habit.id) ?? [];
          return (
            <ListRow
              key={habit.id}
              leading={
                <DoneToggle
                  label={t('goals.habits.todayToggle', { name: habit.name })}
                  done={days.includes(today)}
                  onChange={(checked) => void checkIn(habit, today, checked)}
                />
              }
              title={habit.name}
              subtitle={thisPeriodText(t, habit, days, today)}
            />
          );
        })
      )}
      <ListRow to={GOALS_HABITS_PATH} title={t('goals.habits.all')} />
    </GroupedSection>
  );
}
