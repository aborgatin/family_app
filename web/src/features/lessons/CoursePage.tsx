import { useState } from 'react';
import { useTranslation } from 'react-i18next';
import { useLocation, useNavigate, useParams } from 'react-router';
import { capitalized } from '@/shared/text';
import {
  Button,
  EmptyState,
  GroupedSection,
  ListRow,
  openedFromBack,
  Page,
  Sections,
} from '@/shared/ui';
import { scheduleText } from './courseRows';
import { EditCourseSheet } from './EditCourseSheet';
import { HistorySection } from './HistorySection';
import { LESSONS_PATH } from './lessonsPaths';
import { countNumber } from './lessonTexts';
import { NextLessonsSection } from './NextLessonsSection';
import { useCourses } from './useCourses';

/**
 * A Course's screen (`/lessons/:courseId`), back to the Courses, or to the Child page it was opened
 * from: its name as the large title, and under it whose it is and its weekdays («Маша · пн, ср,
 * пт»; for the Member's own the weekdays alone, «Пн, ср»). Then how many paid Lessons are left, the
 * next Lessons and the history. «Изменить» opens its form, which also deletes it. An unknown Course,
 * or one deleted while the screen is open, says so.
 */
export function CoursePage() {
  const { t } = useTranslation();
  const { courseId } = useParams();
  const navigate = useNavigate();
  const { load, save, remove } = useCourses();
  const [editing, setEditing] = useState(false);
  const back = openedFromBack(useLocation().state) ?? {
    to: LESSONS_PATH,
    title: t('lessons.title'),
  };

  const group =
    load.status === 'ready'
      ? load.value.find(({ courses }) => courses.some(({ id }) => id === courseId))
      : undefined;
  const course = group?.courses.find(({ id }) => id === courseId);
  if (group === undefined || course === undefined) {
    return (
      <Page title={t('lessons.course')} back={back}>
        <EmptyState role="status">
          {load.status === 'ready' ? t('lessons.notFound') : t('common.loading')}
        </EmptyState>
      </Page>
    );
  }

  const schedule = scheduleText(t, course.weekdays);
  return (
    <Page
      title={course.name}
      subtitle={
        group.child === undefined ? capitalized(schedule) : `${group.child.name} · ${schedule}`
      }
      back={back}
      actions={
        <Button
          onClick={() => {
            setEditing(true);
          }}
        >
          {t('ui.edit')}
        </Button>
      }
    >
      <Sections>
        <GroupedSection>
          <ListRow title={t('lessons.leftLabel')} {...countNumber(t, course.lessons.left)} />
        </GroupedSection>
        <NextLessonsSection lessons={course.lessons.next} />
        <HistorySection lessons={course.lessons.past} />
      </Sections>
      {editing && (
        <EditCourseSheet
          course={course}
          save={(changes) => save(course.id, changes)}
          remove={() => {
            // Leave first: the Course is gone from the local store as soon as it is deleted.
            void navigate(back.to, { replace: true });
            void remove(course.id);
          }}
          onClose={() => {
            setEditing(false);
          }}
        />
      )}
    </Page>
  );
}
