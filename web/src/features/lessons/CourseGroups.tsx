import { useTranslation } from 'react-i18next';
import { GroupedSection } from '@/shared/ui';
import { CourseRow } from './CourseRow';
import type { CourseGroup } from './useCourses';

/**
 * Courses by person, a `GroupedSection` each: the Child's name, or «Мои» for the Member's own;
 * `state` goes into the history entry a row opens (`openedFrom`).
 */
export function CourseGroups({
  groups,
  state,
}: {
  groups: readonly CourseGroup[];
  state?: unknown;
}) {
  const { t } = useTranslation();
  return groups.map(({ child, courses }) => (
    <GroupedSection key={child?.id ?? 'mine'} header={child?.name ?? t('lessons.mine')}>
      {courses.map((course) => (
        <CourseRow key={course.id} course={course} state={state} />
      ))}
    </GroupedSection>
  ));
}
