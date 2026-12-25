import { useState } from 'react';
import { useTranslation } from 'react-i18next';
import {
  Button,
  EmptyState,
  GroupedSection,
  IconSquare,
  ListRow,
  Page,
  Sections,
} from '@/shared/ui';
import { courseIcon, scheduleText } from './courseRows';
import { coursePath } from './lessonsPaths';
import { NewCourseSheet } from './NewCourseSheet';
import { newCourseId, useCourses } from './useCourses';

interface LessonsPageProps {
  /** Path of Home, where the screen goes back to. */
  homePath: string;
}

/**
 * The Courses «Занятия» (`/lessons`), back to Home: a group per Child with Courses, in Home's
 * order, then «Мои»; in each the Courses by name, with their icon and weekdays, opening the
 * Course's screen. «+» in the nav bar opens «Новое занятие»; with no Course yet, so does the button
 * under what will be here.
 */
export function LessonsPage({ homePath }: LessonsPageProps) {
  const { t } = useTranslation();
  const { load, create } = useCourses();
  // The id of the Course being added, made once when its sheet opens (S3).
  const [addingId, setAddingId] = useState<string>();
  const add = () => {
    setAddingId(newCourseId());
  };

  return (
    <Page
      title={t('lessons.title')}
      back={{ to: homePath, title: t('app.name') }}
      actions={<Button icon="add" label={t('lessons.add')} onClick={add} />}
    >
      {load.status === 'loading' ? (
        <EmptyState role="status">{t('common.loading')}</EmptyState>
      ) : load.value.length === 0 ? (
        <EmptyState
          action={
            <Button variant="primary" onClick={add}>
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
                <ListRow
                  key={course.id}
                  title={course.name}
                  wrapTitle="twoLines"
                  subtitle={scheduleText(t, course.weekdays)}
                  leading={<IconSquare {...courseIcon(course)} />}
                  to={coursePath(course.id)}
                />
              ))}
            </GroupedSection>
          ))}
        </Sections>
      )}
      {addingId !== undefined && (
        <NewCourseSheet
          key={addingId}
          id={addingId}
          create={create}
          onClose={() => {
            setAddingId(undefined);
          }}
        />
      )}
    </Page>
  );
}
