import { useCourses, type DueCourse } from './useCourses';

/**
 * The Courses due a Payment today that this Member sees (Home «Сегодня», #338), the Children's in
 * Home's order, then their own, each by name. `undefined` until the first local read. Follows the
 * device's day, local writes and pulls.
 */
export function useDueCourses(): readonly DueCourse[] | undefined {
  return useCourses().due;
}
