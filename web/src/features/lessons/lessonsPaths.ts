import { generatePath } from 'react-router';

/** The Courses «Занятия», from Home. */
export const LESSONS_PATH = '/lessons';

/** The finished Courses «Завершённые», from the Courses. */
export const FINISHED_COURSES_PATH = '/lessons/finished';

/** The route of a Course's own screen. */
export const COURSE_PATH = '/lessons/:courseId';

/** The screen of the Course `courseId`. */
export function coursePath(courseId: string): string {
  return generatePath(COURSE_PATH, { courseId });
}
