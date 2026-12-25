import { useState } from 'react';
import { useTranslation } from 'react-i18next';
import { useSession } from '@/features/auth';
import { GOALS_PATH, reviewPath, useGoalsToday } from '@/features/goals';
import { DueCourseRow, useDueCourses } from '@/features/lessons';
import { DueItemRow, useDueItems } from '@/features/lists';
import { useNow } from '@/shared/clock';
import { dayOf, monthName } from '@/shared/dates';
import { GroupedSection, IconSquare, ListRow, openedFrom } from '@/shared/ui';
import { HOME_PATH } from './homePaths';

/** The most todo items shown before «Ещё N». */
const MOST_ITEMS = 5;

/** No Goals: while what they ask is being read. */
const NO_GOALS: ReadonlyMap<string, string> = new Map();

/**
 * «Сегодня» on Home (#209): what needs this Member's attention today; nothing at all without any,
 * or while the local store is being read. Top to bottom:
 * - every Course due a Payment (`useDueCourses`), opening its screen;
 * - the todo items due today or overdue (`useDueItems`), at most `MOST_ITEMS`, then «Ещё N», which
 *   opens the rest in place until «Свернуть» or until the Member leaves Home;
 * - while the Goals switch is on (`useGoalsToday`), «Привычки: 1 из 3» until all are done, opening
 *   the hub, «Оцените ноябрь», opening that Monthly review, and the nearest Goal step that isn't
 *   due yet.
 */
export function TodaySection() {
  const { t } = useTranslation();
  const now = useNow();
  const memberId = useSession().session.member?.id;
  const goals = useGoalsToday(now);
  const { items, setDone } = useDueItems({
    memberId,
    today: dayOf(now),
    activeGoalNames: goals?.activeGoalNames ?? NO_GOALS,
  });
  const courses = useDueCourses();
  const [showAll, setShowAll] = useState(false);

  if (goals === undefined || items === undefined || courses === undefined) return null;
  const { due, nextStep } = items;
  const { habits, toRate } = goals;
  const habitsLeft = habits.done < habits.all;
  if (
    courses.length === 0 &&
    due.length === 0 &&
    !habitsLeft &&
    toRate === undefined &&
    nextStep === undefined
  ) {
    return null;
  }

  const shown = showAll ? due : due.slice(0, MOST_ITEMS);
  return (
    <GroupedSection header={t('home.today.title')}>
      {courses.map((row) => (
        <DueCourseRow
          key={row.course.id}
          due={row}
          state={openedFrom({ to: HOME_PATH, title: t('app.name') })}
        />
      ))}
      {shown.map((row) => (
        <DueItemRow key={row.item.id} due={row} setDone={setDone} />
      ))}
      {due.length > MOST_ITEMS && (
        <ListRow
          title={
            showAll
              ? t('home.today.less')
              : t('home.today.more', { number: due.length - MOST_ITEMS })
          }
          accent
          onClick={() => {
            setShowAll(!showAll);
          }}
        />
      )}
      {habitsLeft && (
        <ListRow
          to={GOALS_PATH}
          leading={<IconSquare icon="target" color="orange" />}
          title={t('home.today.habits', habits)}
        />
      )}
      {toRate !== undefined && (
        <ListRow
          to={reviewPath(toRate)}
          leading={<IconSquare icon="star" color="orange" />}
          title={t('home.today.rate', { month: monthName(toRate) })}
        />
      )}
      {nextStep !== undefined && <DueItemRow due={nextStep} setDone={setDone} />}
    </GroupedSection>
  );
}
