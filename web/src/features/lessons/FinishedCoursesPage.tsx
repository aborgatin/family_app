import { useTranslation } from 'react-i18next';
import { EmptyState, openedFrom, Page, Sections } from '@/shared/ui';
import { CourseGroups } from './CourseGroups';
import { FINISHED_COURSES_PATH, LESSONS_PATH } from './lessonsPaths';
import { useCourses } from './useCourses';

/**
 * «Завершённые» (`/lessons/finished`), back to the Courses: the finished ones by person as there,
 * with the weekdays they had and their count or debt; each opens its screen, which goes back here.
 */
export function FinishedCoursesPage() {
  const { t } = useTranslation();
  const { finished } = useCourses();
  const title = t('lessons.finished');

  return (
    <Page title={title} back={{ to: LESSONS_PATH, title: t('lessons.title') }}>
      {finished.status === 'loading' || finished.value.length === 0 ? (
        <EmptyState role="status">
          {finished.status === 'loading' ? t('common.loading') : t('lessons.noFinished')}
        </EmptyState>
      ) : (
        <Sections>
          <CourseGroups
            groups={finished.value}
            state={openedFrom({ to: FINISHED_COURSES_PATH, title })}
          />
        </Sections>
      )}
    </Page>
  );
}
