import { useTranslation } from 'react-i18next';
import { IconSquare, ListRow } from '@/shared/ui';
import { courseIcon, scheduleText } from './courseRows';
import { coursePath } from './lessonsPaths';
import { countValue } from './lessonTexts';
import type { ShownCourse } from './useCourses';

/**
 * A Course as a row of a `GroupedSection`: its icon, its name (cut on the second line), its
 * weekdays and how many paid Lessons are left («6 уроков», red «долг 1»); opens its screen, `state`
 * going into the history entry (`openedFrom`).
 */
export function CourseRow({ course, state }: { course: ShownCourse; state?: unknown }) {
  const { t } = useTranslation();
  return (
    <ListRow
      title={course.name}
      wrapTitle="twoLines"
      subtitle={scheduleText(t, course.weekdays)}
      leading={<IconSquare {...courseIcon(course)} />}
      {...countValue(t, course.standing.left)}
      to={coursePath(course.id)}
      state={state}
    />
  );
}
