import { useTranslation } from 'react-i18next';
import { useNow } from '@/shared/clock';
import { dayOf } from '@/shared/dates';
import { IconSquare, ListRow } from '@/shared/ui';
import { courseIcon } from './courseRows';
import { coursePath } from './lessonsPaths';
import { countValue, courseLine } from './lessonTexts';
import type { ShownCourse } from './useCourses';

/**
 * A Course as a row of a `GroupedSection`: its icon, its name (cut on the second line), its
 * weekdays, or the Break it is in unless it is finished, and how many paid Lessons are left («6
 * уроков», orange when a Payment is near, red «долг 1»); opens its screen, `state` going into the
 * history entry (`openedFrom`).
 */
export function CourseRow({ course, state }: { course: ShownCourse; state?: unknown }) {
  const { t } = useTranslation();
  const today = dayOf(useNow());
  return (
    <ListRow
      title={course.name}
      wrapTitle="twoLines"
      subtitle={courseLine(t, course, today)}
      leading={<IconSquare {...courseIcon(course)} />}
      {...countValue(t, course)}
      to={coursePath(course.id)}
      state={state}
    />
  );
}
