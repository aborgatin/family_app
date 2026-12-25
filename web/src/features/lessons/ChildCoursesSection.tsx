import { useState } from 'react';
import { useTranslation } from 'react-i18next';
import { childPath } from '@/features/children';
import { GroupedSection, ListRow, LoadingRow, openedFrom } from '@/shared/ui';
import { CourseRow } from './CourseRow';
import { NewCourseSheet } from './NewCourseSheet';
import { newCourseId, useCourses } from './useCourses';

interface ChildCoursesSectionProps {
  /** The Child whose Courses to show, on their Child page. */
  childId: string;
}

/**
 * «Занятия» on the Child page: that Child's Courses by name, the same rows as in the list
 * (`CourseRow`), then «Добавить занятие», which opens «Новое занятие» with this Child chosen.
 */
export function ChildCoursesSection({ childId }: ChildCoursesSectionProps) {
  const { t } = useTranslation();
  const { load, create } = useCourses();
  // The id of the Course being added, made once when its sheet opens (S3).
  const [addingId, setAddingId] = useState<string>();

  const group =
    load.status === 'ready' ? load.value.find(({ child }) => child?.id === childId) : undefined;
  // A Course opened here goes back to this Child page.
  const state =
    group?.child && openedFrom({ to: childPath(group.child.id), title: group.child.name });

  return (
    <>
      <GroupedSection
        header={t('lessons.title')}
        after={
          load.status === 'loading' ? (
            <LoadingRow />
          ) : (
            <ListRow
              accent
              title={t('lessons.addToChild')}
              onClick={() => {
                setAddingId(newCourseId());
              }}
            />
          )
        }
      >
        {group?.courses.map((course) => (
          <CourseRow key={course.id} course={course} state={state} />
        ))}
      </GroupedSection>
      {addingId !== undefined && (
        <NewCourseSheet
          key={addingId}
          id={addingId}
          childId={childId}
          create={create}
          onClose={() => {
            setAddingId(undefined);
          }}
        />
      )}
    </>
  );
}
