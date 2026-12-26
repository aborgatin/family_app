import { useState } from 'react';
import { useTranslation } from 'react-i18next';
import { useLocation, useNavigate, useParams } from 'react-router';
import { useNow } from '@/shared/clock';
import { dayOf } from '@/shared/dates';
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
import { AddLessonSheet } from './AddLessonSheet';
import { BreakSheet } from './BreakSheet';
import { courseHistory } from './courseHistory';
import { upcomingLessons, type Lesson } from './courseLessons';
import { scheduleText, type CourseBreak, type CoursePayment } from './courseRows';
import { EditCourseSheet } from './EditCourseSheet';
import { HistorySection } from './HistorySection';
import { LessonSheet } from './LessonSheet';
import { LESSONS_PATH } from './lessonsPaths';
import { breakText, countNumber } from './lessonTexts';
import { NextLessonsSection } from './NextLessonsSection';
import { PaymentSheet } from './PaymentSheet';
import { newBreakId, newLessonId, newPaymentId, useCourses } from './useCourses';

/** How many of the nearest Lessons the screen opens with, and how many more a tap shows. */
const LESSONS_AT_FIRST = 3;
const LESSONS_MORE = 5;

/**
 * A Course's screen (`/lessons/:courseId`), back to the Courses, or to the Child page it was opened
 * from: its name as the large title, and under it whose it is and its weekdays («Маша · пн, ср,
 * пт»; for the Member's own the weekdays alone, «Пн, ср»). Then how many paid Lessons are left,
 * «Добавить оплату», the next Lessons, the Break that isn't over and the history: a Lesson opens
 * its sheet, a Payment the same one as a new Payment, an ended Break the one of «Перерыв». A
 * finished Course says so («Маша · пн, ср, пт · завершено») and has no Lessons to add nor
 * «Перерыв». «Изменить» opens its form, which also finishes, resumes and deletes it. An unknown
 * Course, or one deleted while the screen is open, says so.
 */
export function CoursePage() {
  const { t } = useTranslation();
  const { courseId } = useParams();
  const navigate = useNavigate();
  const {
    load,
    finished,
    save,
    finish,
    resume,
    remove,
    recordPayment,
    correctPayment,
    deletePayment,
    changeLesson,
    addLesson,
    deleteLesson,
    saveBreak,
    deleteBreak,
  } = useCourses();
  const [editing, setEditing] = useState(false);
  // The sheet «Оплата», while it is open: a new Payment, under the id made for it, or a known one.
  const [paying, setPaying] = useState<{ id: string; payment?: CoursePayment }>();
  const [openLesson, setOpenLesson] = useState<Lesson>();
  // How many of the nearest Lessons are on the screen; «Показать ещё» adds to it.
  const [lessonsShown, setLessonsShown] = useState(LESSONS_AT_FIRST);
  const today = dayOf(useNow());
  // «Добавить урок», while it is open: the id made for the Lesson.
  const [addingId, setAddingId] = useState<string>();
  // The sheet «Перерыв», while it is open: a new Break, under the id made for it, or the one there is.
  const [openBreak, setOpenBreak] = useState<{ id: string; opened?: CourseBreak }>();
  const back = openedFromBack(useLocation().state) ?? {
    to: LESSONS_PATH,
    title: t('lessons.title'),
  };

  const group = [load, finished]
    .flatMap((loaded) => (loaded.status === 'ready' ? loaded.value : []))
    .find(({ courses }) => courses.some(({ id }) => id === courseId));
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

  const { currentBreak } = course;
  const isFinished = course.finishedDay !== null;
  const upcoming = upcomingLessons(course, today, lessonsShown);
  const schedule = [
    scheduleText(t, course.weekdays),
    ...(isFinished ? [t('lessons.finishedMark')] : []),
  ].join(' · ');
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
          <ListRow title={t('lessons.leftLabel')} {...countNumber(t, course.standing.left)} />
        </GroupedSection>
        <Button
          variant="primary"
          onClick={() => {
            setPaying({ id: newPaymentId() });
          }}
        >
          {t('lessons.recordPayment')}
        </Button>
        {(!isFinished || course.standing.next.length > 0) && (
          <NextLessonsSection
            lessons={upcoming.lessons}
            onShowMore={
              upcoming.more
                ? () => {
                    setLessonsShown(lessonsShown + LESSONS_MORE);
                  }
                : undefined
            }
            onOpenLesson={setOpenLesson}
            onAdd={
              isFinished
                ? undefined
                : () => {
                    setAddingId(newLessonId());
                  }
            }
          />
        )}
        {!isFinished && (
          <GroupedSection>
            <ListRow
              title={t('lessons.break')}
              value={currentBreak === undefined ? t('lessons.noBreak') : breakText(t, currentBreak)}
              onClick={() => {
                setOpenBreak(
                  currentBreak === undefined
                    ? { id: newBreakId() }
                    : { id: currentBreak.id, opened: currentBreak },
                );
              }}
            />
          </GroupedSection>
        )}
        <HistorySection
          entries={courseHistory(course.standing.past, course.payments, course.endedBreaks)}
          onOpenLesson={setOpenLesson}
          onOpenPayment={(payment) => {
            setPaying({ id: payment.id, payment });
          }}
          onOpenBreak={(ended) => {
            setOpenBreak({ id: ended.id, opened: ended });
          }}
        />
      </Sections>
      {editing && (
        <EditCourseSheet
          course={course}
          save={(changes) => save(course.id, changes)}
          finish={() => finish(course)}
          resume={() => resume(course)}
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
      {paying !== undefined && (
        <PaymentSheet
          course={course}
          payment={paying.payment}
          save={(details) =>
            paying.payment === undefined
              ? recordPayment(paying.id, course.id, details)
              : correctPayment(paying.id, details)
          }
          remove={deletePayment}
          onClose={() => {
            setPaying(undefined);
          }}
        />
      )}
      {openLesson !== undefined && (
        <LessonSheet
          course={course}
          lesson={openLesson}
          save={(outcome) => changeLesson(course, openLesson, outcome)}
          remove={deleteLesson}
          onClose={() => {
            setOpenLesson(undefined);
          }}
        />
      )}
      {addingId !== undefined && (
        <AddLessonSheet
          course={course}
          add={(day) => addLesson(addingId, course.id, day)}
          onClose={() => {
            setAddingId(undefined);
          }}
        />
      )}
      {openBreak !== undefined && (
        <BreakSheet
          course={course}
          opened={openBreak.opened}
          save={(days) => saveBreak(openBreak.id, course.id, days)}
          remove={deleteBreak}
          onClose={() => {
            setOpenBreak(undefined);
          }}
        />
      )}
    </Page>
  );
}
