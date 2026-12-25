import { useTranslation } from 'react-i18next';
import { Button, EmptyState, GroupedSection, ListRow, Page, Sections } from '@/shared/ui';
import { CourseGroups } from './CourseGroups';
import { FINISHED_COURSES_PATH } from './lessonsPaths';
import { useCourses } from './useCourses';
import { useNewCourseSheet } from './useNewCourseSheet';

interface LessonsPageProps {
  /** Path of Home, where the screen goes back to. */
  homePath: string;
}

/**
 * The Courses «Занятия» (`/lessons`), back to Home: a group per Child with Courses, in Home's
 * order, then «Мои»; in each the Courses by name (`CourseRow`), opening the Course's screen; at the
 * end «Завершённые» with their number, when there are any. «+» in the nav bar opens «Новое
 * занятие»; with no Course yet, so does the button under what will be here.
 */
export function LessonsPage({ homePath }: LessonsPageProps) {
  const { t } = useTranslation();
  const { load, finished, create } = useCourses();
  const newCourse = useNewCourseSheet(create);
  const finishedCount =
    finished.status === 'ready' ? finished.value.flatMap(({ courses }) => courses).length : 0;

  return (
    <Page
      title={t('lessons.title')}
      back={{ to: homePath, title: t('app.name') }}
      actions={<Button icon="add" label={t('lessons.add')} onClick={newCourse.open} />}
    >
      {load.status === 'loading' ? (
        <EmptyState role="status">{t('common.loading')}</EmptyState>
      ) : load.value.length === 0 && finishedCount === 0 ? (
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
          <CourseGroups groups={load.value} />
          {finishedCount > 0 && (
            <GroupedSection>
              <ListRow
                title={t('lessons.finished')}
                value={finishedCount}
                to={FINISHED_COURSES_PATH}
              />
            </GroupedSection>
          )}
        </Sections>
      )}
      {newCourse.sheet}
    </Page>
  );
}
