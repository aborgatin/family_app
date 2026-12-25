import { useTranslation } from 'react-i18next';
import { IconSquare, ListRow } from '@/shared/ui';
import { courseIcon } from './courseRows';
import { coursePath } from './lessonsPaths';
import { dueLine } from './lessonTexts';
import type { DueCourse } from './useCourses';

/**
 * A Course due a Payment as a row on Home («Сегодня»): its icon, «Оплатить: Плавание», under it
 * whose it is, unless the Member's own, and how many paid Lessons are left; opens its screen,
 * `state` going into the history entry (`openedFrom`).
 */
export function DueCourseRow({ due, state }: { due: DueCourse; state?: unknown }) {
  const { t } = useTranslation();
  const { child, course } = due;
  return (
    <ListRow
      to={coursePath(course.id)}
      state={state}
      leading={<IconSquare {...courseIcon(course)} />}
      title={t('lessons.payFor', { name: course.name })}
      subtitle={dueLine(t, course.standing.left, child?.name)}
    />
  );
}
