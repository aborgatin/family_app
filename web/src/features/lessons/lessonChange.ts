import type { RowDelete, RowWrite } from '@/shared/sync';
import { lessonChangeId, type LessonChange } from './courseRows';
import {
  hasScheduledLesson,
  isChanged,
  keepsMove,
  type CourseRecords,
  type Lesson,
} from './courseLessons';

/*
 * What a Member's word on a Lesson makes of its Course's stored changes. Pure, so
 * `courseLessonsRandom.test.ts` can check on many Courses that no Lesson is lost or doubled.
 */

/** What a Member says of a Lesson in its sheet. */
export type LessonOutcome =
  /**
   * It takes place, or did: a scheduled one on its scheduled day, or, moved from a day that has no
   * Lesson any more, on the day it is on; an added one on its own.
   */
  | { kind: 'held' }
  /**
   * To another day. From a day that has no Lesson any more it becomes an added one there when the
   * rule would drop the move (`keepsMove`).
   */
  | { kind: 'moved'; day: string }
  /** It doesn't take place on the day it is on; `stillCounts`: it uses up a paid one all the same. */
  | { kind: 'cancelled'; stillCounts: boolean };

/** What is stored of a Lesson added on `day`. */
export function addedLesson(courseId: string, day: string): Omit<LessonChange, 'id'> {
  return { courseId, scheduledDay: null, day, cancelled: false, stillCounts: false };
}

/** The writes and deletes that make `outcome` of the Lesson; `newId` makes an added Lesson's id. */
export function lessonChangeRows(
  course: Pick<CourseRecords, 'firstDay' | 'finishedDay' | 'schedules' | 'breaks'> & { id: string },
  lesson: Lesson,
  outcome: LessonOutcome,
  newId: () => string,
): (RowWrite | RowDelete)[] {
  const table = 'lesson_change';
  const scheduledDay = lesson.addedId === undefined ? (lesson.movedFrom ?? lesson.day) : null;
  const id = lesson.addedId ?? lessonChangeId(course.id, lesson.movedFrom ?? lesson.day);
  if (
    outcome.kind === 'moved' &&
    scheduledDay !== null &&
    !keepsMove(course, scheduledDay, outcome.day)
  ) {
    // The rule would drop the move, from a day that has no Lesson any more: it is added there.
    return [
      { table, id, delete: true },
      { table, id: newId(), fields: { ...addedLesson(course.id, outcome.day) } },
    ];
  }
  // Without its change, a Lesson moved from a day that has none any more would be gone.
  const hasOwnDay = lesson.movedFrom === undefined || hasScheduledLesson(course, lesson.movedFrom);
  const asScheduled =
    (outcome.kind === 'held' && hasOwnDay) ||
    (outcome.kind === 'moved' && outcome.day === scheduledDay);
  if (asScheduled && scheduledDay !== null) {
    // Only what differs from the schedule is stored (ADR-0017).
    return isChanged(lesson) ? [{ table, id, delete: true }] : [];
  }
  const fields = {
    courseId: course.id,
    scheduledDay,
    day: outcome.kind === 'moved' ? outcome.day : lesson.day,
    cancelled: outcome.kind === 'cancelled',
    stillCounts: outcome.kind === 'cancelled' && outcome.stillCounts,
  };
  return [{ table, id, fields }];
}
