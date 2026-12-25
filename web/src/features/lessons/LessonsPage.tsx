import { useTranslation } from 'react-i18next';
import { Button, EmptyState, GroupedSection, Page, Sections } from '@/shared/ui';
import { CourseRow } from './CourseRow';
import { useCourses } from './useCourses';
import { useNewCourseSheet } from './useNewCourseSheet';

interface LessonsPageProps {
  /** Path of Home, where the screen goes back to. */
  homePath: string;
}

/**
 * The Courses «Занятия» (`/lessons`), back to Home: a group per Child with Courses, in Home's
 * order, then «Мои»; in each the Courses by name (`CourseRow`), opening the Course's screen. «+» in
 * the nav bar opens «Новое занятие»; with no Course yet, so does the button under what will be here.
 */
export function LessonsPage({ homePath }: LessonsPageProps) {
  const { t } = useTranslation();
  const { load, create } = useCourses();
  const newCourse = useNewCourseSheet(create);

  return (
    <Page
      title={t('lessons.title')}
      back={{ to: homePath, title: t('app.name') }}
      actions={<Button icon="add" label={t('lessons.add')} onClick={newCourse.open} />}
    >
      {load.status === 'loading' ? (
        <EmptyState role="status">{t('common.loading')}</EmptyState>
      ) : load.value.length === 0 ? (
        <EmptyState
          action={
            <Button variant="primary" onClick={newCourse.open}>
              {t('lessons.add')}
            </Button>
          }
        >
          {t('lessons.empty')}
        </EmptyState>
      ) : (
        <Sections>
          {load.value.map(({ child, courses }) => (
            <GroupedSection key={child?.id ?? 'mine'} header={child?.name ?? t('lessons.mine')}>
              {courses.map((course) => (
                <CourseRow key={course.id} course={course} />
              ))}
            </GroupedSection>
          ))}
        </Sections>
      )}
      {newCourse.sheet}
    </Page>
  );
}
