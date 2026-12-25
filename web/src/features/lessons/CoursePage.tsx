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
import { AddLessonSheet } from './AddLessonSheet';
import { courseHistory } from './courseHistory';
import type { Lesson } from './courseLessons';
import { scheduleText, type CoursePayment } from './courseRows';
import { EditCourseSheet } from './EditCourseSheet';
import { HistorySection } from './HistorySection';
import { LessonSheet } from './LessonSheet';
import { LESSONS_PATH } from './lessonsPaths';
import { countNumber } from './lessonTexts';
import { NextLessonsSection } from './NextLessonsSection';
import { PaymentSheet } from './PaymentSheet';
import { newLessonId, newPaymentId, useCourses } from './useCourses';

/**
 * A Course's screen (`/lessons/:courseId`), back to the Courses, or to the Child page it was opened
 * from: its name as the large title, and under it whose it is and its weekdays («Маша · пн, ср,
 * пт»; for the Member's own the weekdays alone, «Пн, ср»). Then how many paid Lessons are left,
 * «Отметить оплату», the next Lessons and the history: a Lesson opens its sheet, a Payment the
 * same one as a new Payment. «Изменить» opens its form, which also deletes it. An unknown Course, or
 * one deleted while the screen is open, says so.
 */
export function CoursePage() {
  const { t } = useTranslation();
  const { courseId } = useParams();
  const navigate = useNavigate();
  const {
    load,
    save,
    remove,
    recordPayment,
    correctPayment,
    deletePayment,
    changeLesson,
    addLesson,
    deleteLesson,
  } = useCourses();
  const [editing, setEditing] = useState(false);
  // The sheet «Оплата», while it is open: a new Payment, under the id made for it, or a known one.
  const [paying, setPaying] = useState<{ id: string; payment?: CoursePayment }>();
  const [openLesson, setOpenLesson] = useState<Lesson>();
  // «Добавить урок», while it is open: the id made for the Lesson.
  const [addingId, setAddingId] = useState<string>();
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
        <NextLessonsSection
          lessons={course.standing.next}
          onOpenLesson={setOpenLesson}
          onAdd={() => {
            setAddingId(newLessonId());
          }}
        />
        <HistorySection
          entries={courseHistory(course.standing.past, course.payments)}
          onOpenLesson={setOpenLesson}
          onOpenPayment={(payment) => {
            setPaying({ id: payment.id, payment });
          }}
        />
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
          save={(outcome) => changeLesson(course.id, openLesson, outcome)}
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
    </Page>
  );
}
