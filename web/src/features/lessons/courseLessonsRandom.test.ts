import { expect, it } from 'vitest';
import { addDays } from '@/shared/dates';
import { Dice, randomCourse, type RandomCourse } from '@/test/randomCourses';
import { courseLessons, isDue, lessonKey, type Lesson } from './courseLessons';
import type { LessonChange } from './courseRows';
import { lessonChangeRows, type LessonOutcome } from './lessonChange';
import { isLessonDay } from './lessonLimits';

// The counting rule over random Courses (ADR-0017), where the example cases stop: records that meet
// in ways nobody wrote down. The same Courses in every run.

const ABOUT =
  "Random Courses and the web rule's answers for them, written by courseLessonsRandom.test.ts and " +
  "run by the server's LessonsRuleCasesTest, so both sides agree beyond courseLessons.json (its " +
  '_about says how to read a case). After a change to the rule: `npx vitest run -u ' +
  'src/features/lessons/courseLessonsRandom.test.ts`, never by hand.';

it('gives the answers the server is held to', async () => {
  const dice = new Dice(330);
  const cases = Array.from({ length: 300 }, (_, number) => {
    const { records, today } = randomCourse(dice, number);
    const lessons = courseLessons(records, today);
    const course = {
      ...records,
      // As in courseLessons.json: only an added Lesson's change has an id.
      changes: records.changes.map(({ id, scheduledDay, day, cancelled, stillCounts }) => ({
        ...(scheduledDay === null && { id }),
        scheduledDay,
        day,
        cancelled,
        stillCounts,
      })),
    };
    const expected = { ...lessons, due: isDue(records, lessons, today) };
    return JSON.stringify({ name: `random ${String(number + 1)}`, course, today, expected });
  });
  await expect(
    `{\n"_about": ${JSON.stringify(ABOUT)},\n"cases": [\n${cases.join(',\n')}\n]}\n`,
  ).toMatchFileSnapshot('./cases/courseLessonsRandom.json');
});

it('changes one Lesson and no other, whatever the Member says of it', () => {
  const dice = new Dice(331);
  let tried = 0;
  for (let number = 0; number < 600; number += 1) {
    const course = randomCourse(dice, number);
    const { records, today } = course;
    const { next, past } = courseLessons(records, today);
    const before = allLessons(course);
    for (const lesson of [...next, ...past].filter(() => dice.oneIn(2))) {
      const day = addDays(today, dice.roll(60) - 30);
      const outcomes: LessonOutcome[] = [
        { kind: 'held' },
        { kind: 'cancelled', stillCounts: dice.oneIn(2) },
        ...(isLessonDay(day, records, today) ? [{ kind: 'moved', day } as const] : []),
      ];
      for (const outcome of outcomes) {
        tried += 1;
        const after = allLessons(changed(course, lesson, outcome));
        const others = before.filter((other) => lessonKey(other) !== lessonKey(lesson));
        const [result, ...more] = without(after, others);
        const days = {
          held: [lesson.day, lesson.movedFrom],
          cancelled: [lesson.day],
          moved: [day],
        }[outcome.kind];
        // One `expect` for all of it: thousands of them are a good part of the test's time.
        expect(
          {
            lessons: after.length,
            othersChanged: more,
            cancelled: result?.cancelled ?? false,
            onItsDay: days.some((expected) => expected === result?.day),
          },
          JSON.stringify({ course, lesson, outcome, result }),
        ).toEqual({
          lessons: before.length,
          othersChanged: [],
          cancelled: outcome.kind === 'cancelled',
          onItsDay: true,
        });
      }
    }
  }
  expect(tried).toBeGreaterThan(3000);
});

/** Every Lesson for two months after today, not only the nearest ones: seen from after them. */
function allLessons({ records, today }: RandomCourse): Lesson[] {
  return courseLessons(records, addDays(today, 60)).past;
}

/** The Course once the writes for `outcome` are in its stored changes. */
function changed(course: RandomCourse, lesson: Lesson, outcome: LessonOutcome): RandomCourse {
  const { id, records } = course;
  const changes = new Map(records.changes.map((change) => [change.id, change]));
  for (const row of lessonChangeRows({ ...records, id }, lesson, outcome, () => 'new')) {
    if ('delete' in row) changes.delete(row.id);
    else changes.set(row.id, { id: row.id, ...row.fields } as LessonChange);
  }
  return { ...course, records: { ...records, changes: [...changes.values()] } };
}

/** `lessons` without one of each of `others`. */
function without(lessons: readonly Lesson[], others: readonly Lesson[]): Lesson[] {
  const taken = others.map((other) => JSON.stringify(other));
  return lessons.filter((lesson) => {
    const index = taken.indexOf(JSON.stringify(lesson));
    if (index >= 0) taken.splice(index, 1);
    return index < 0;
  });
}
