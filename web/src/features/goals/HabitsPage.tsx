import { useState } from 'react';
import { useTranslation } from 'react-i18next';
import { Navigate } from 'react-router';
import { dayOf } from '@/shared/dates';
import {
  ActionSheet,
  GroupedSection,
  HabitWeekGrid,
  ListRow,
  LoadingRow,
  Page,
  Sections,
} from '@/shared/ui';
import { GOALS_PATH } from './goalsPaths';
import { deleteHabitText, streakText, weekGridDays } from './habitTexts';
import { NewHabitSheet } from './NewHabitSheet';
import { useCheckIns } from './useCheckIns';
import { useGoals } from './useGoals';
import { newHabitId, useHabits, type Habit } from './useHabits';
import { useGoalsSwitch } from './useGoalsSwitch';
import { useLifeAreas } from './useLifeAreas';

interface HabitsPageProps {
  /** Path of Home, where the screen goes while the Goals switch is off. */
  homePath: string;
}

/**
 * «Привычки» (`/goals/habits`, from «Все привычки» on the hub), back to the hub: each active Habit
 * by creation, a group of its own with its row (the name and «Серия: 5 дней»; a tap offers
 * «Остановить» and «Удалить») and its week grid, past days and today tappable; then the stopped
 * ones in «Остановленные», collapsed («Показать»), offering «Возобновить» and «Удалить»; then «+
 * Новая привычка». Deleting asks «Удалить «Бег»? Отметки удалятся.», naming the Goals counting it
 * (`deleteHabitText`), and offers «Остановить» instead for an active one. Not reachable while the
 * Goals switch is off: it goes to Home.
 */
export function HabitsPage({ homePath }: HabitsPageProps) {
  const { t } = useTranslation();
  const { enabled } = useGoalsSwitch();
  if (enabled === false) return <Navigate to={homePath} replace />;
  return (
    <Page title={t('goals.habits.title')} back={{ to: GOALS_PATH, title: t('goals.title') }}>
      <Sections>
        <HabitsSections />
      </Sections>
    </Page>
  );
}

function HabitsSections() {
  const { t } = useTranslation();
  const habits = useHabits();
  const { load: checkIns, daysByHabit, checkIn } = useCheckIns();
  const areas = useLifeAreas().load;
  const goals = useGoals().load;
  // The id of the Habit being added, made once when the sheet opens (S3).
  const [addingId, setAddingId] = useState<string>();
  const [showingStopped, setShowingStopped] = useState(false);
  // The Habit whose actions are open, and the one being deleted.
  const [acting, setActing] = useState<Habit>();
  const [deleting, setDeleting] = useState<Habit>();

  if (habits.load.status !== 'ready' || checkIns.status !== 'ready') {
    return (
      <GroupedSection>
        <LoadingRow />
      </GroupedSection>
    );
  }

  const today = dayOf(new Date());
  const all = habits.load.value;
  const active = all.filter((habit) => !habit.stopped);
  const stopped = all.filter((habit) => habit.stopped);
  const daysOf = (habit: Habit) => daysByHabit.get(habit.id) ?? [];
  const habitRow = (habit: Habit) => (
    <ListRow
      key={habit.id}
      title={habit.name}
      subtitle={streakText(t, habit, daysOf(habit), today)}
      onClick={() => {
        setActing(habit);
      }}
    />
  );

  return (
    <>
      {addingId !== undefined && (
        <NewHabitSheet
          key={addingId}
          id={addingId}
          areas={areas.status === 'ready' ? areas.value : []}
          create={habits.create}
          onClose={() => {
            setAddingId(undefined);
          }}
        />
      )}
      {active.map((habit) => (
        <GroupedSection key={habit.id} label={habit.name}>
          {habitRow(habit)}
          <HabitWeekGrid
            label={t('goals.habits.week', { name: habit.name })}
            days={weekGridDays(t, daysOf(habit), today)}
            onChange={(day, checked) => void checkIn(habit, day, checked)}
          />
        </GroupedSection>
      ))}
      {stopped.length > 0 && (
        <GroupedSection
          header={t('goals.habits.stopped')}
          action={{
            label: showingStopped ? t('goals.habits.hide') : t('goals.habits.show'),
            expanded: showingStopped,
            onClick: () => {
              setShowingStopped(!showingStopped);
            },
          }}
        >
          {showingStopped && stopped.map(habitRow)}
        </GroupedSection>
      )}
      <GroupedSection messages={[all.length === 0 && { text: t('goals.habits.none') }]}>
        <ListRow
          accent
          title={t('goals.habits.add')}
          onClick={() => {
            setAddingId(newHabitId());
          }}
        />
      </GroupedSection>
      <ActionSheet
        open={acting !== undefined}
        onOpenChange={(open) => {
          if (!open) setActing(undefined);
        }}
        title={acting?.name ?? ''}
        actions={
          acting === undefined
            ? []
            : [
                acting.stopped
                  ? { label: t('goals.habits.resume'), onSelect: () => void habits.resume(acting) }
                  : { label: t('goals.habits.stop'), onSelect: () => void habits.stop(acting) },
                {
                  label: t('goals.habits.delete'),
                  destructive: true,
                  onSelect: () => {
                    setDeleting(acting);
                  },
                },
              ]
        }
      />
      <ActionSheet
        open={deleting !== undefined}
        onOpenChange={(open) => {
          if (!open) setDeleting(undefined);
        }}
        title={t('goals.habits.confirmDelete', { name: deleting?.name ?? '' })}
        message={
          deleting &&
          deleteHabitText(
            t,
            deleting,
            goals.status === 'ready' ? goals.value : [],
            daysOf(deleting),
          )
        }
        actions={
          deleting === undefined
            ? []
            : [
                {
                  label: t('goals.habits.delete'),
                  destructive: true,
                  onSelect: () =>
                    void habits.remove(deleting, goals.status === 'ready' ? goals.value : []),
                },
                ...(deleting.stopped
                  ? []
                  : [
                      {
                        label: t('goals.habits.stop'),
                        onSelect: () => void habits.stop(deleting),
                      },
                    ]),
              ]
        }
      />
    </>
  );
}
