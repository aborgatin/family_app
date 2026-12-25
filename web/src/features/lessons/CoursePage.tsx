import { useTranslation } from 'react-i18next';
import { useLocation, useParams } from 'react-router';
import { capitalized } from '@/shared/text';
import { EmptyState, GroupedSection, ListRow, openedFromBack, Page, Sections } from '@/shared/ui';
import { scheduleText } from './courseRows';
import { HistorySection } from './HistorySection';
import { LESSONS_PATH } from './lessonsPaths';
import { countNumber } from './lessonTexts';
import { NextLessonsSection } from './NextLessonsSection';
import { useCourses } from './useCourses';

/**
 * A Course's screen (`/lessons/:courseId`), back to the Courses, or to the Child page it was opened
 * from: its name as the large title, and under it whose it is and its weekdays («Маша · пн, ср,
 * пт»; for the Member's own the weekdays alone, «Пн, ср»). Then how many paid Lessons are left, the
 * next Lessons and the history. An unknown Course, or one deleted while the screen is open, says so.
 */
export function CoursePage() {
  const { t } = useTranslation();
  const { courseId } = useParams();
  const { load } = useCourses();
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
    >
      <Sections>
        <GroupedSection>
          <ListRow title={t('lessons.leftLabel')} {...countNumber(t, course.lessons.left)} />
        </GroupedSection>
        <NextLessonsSection lessons={course.lessons.next} />
        <HistorySection lessons={course.lessons.past} />
      </Sections>
    </Page>
  );
}
