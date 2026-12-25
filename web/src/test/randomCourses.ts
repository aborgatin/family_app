import { addDays } from '@/shared/dates';
import type { Weekday } from '@/shared/ui';
import type { CourseRecords } from '@/features/lessons/courseLessons';
import { lessonChangeId, type LessonChange } from '@/features/lessons/courseRows';

/* Random Courses for `courseLessonsRandom.test.ts`: the same ones for the same seed. */

/** A Course as the rule reads it, its changes with their ids, and the day to ask about. */
export interface RandomCourse {
  id: string;
  records: Omit<CourseRecords, 'changes'> & { changes: LessonChange[] };
  today: string;
}

/** Random numbers that repeat for a seed (mulberry32). */
export class Dice {
  constructor(private state: number) {}

  /** A whole number from 0 to `below` - 1. */
  roll(below: number): number {
    this.state = (this.state + 0x6d2b79f5) | 0;
    let t = Math.imul(this.state ^ (this.state >>> 15), 1 | this.state);
    t = (t + Math.imul(t ^ (t >>> 7), 61 | t)) ^ t;
    return ((t ^ (t >>> 14)) >>> 0) % below;
  }

  /** True in one roll of `n`. */
  oneIn(n: number): boolean {
    return this.roll(n) === 0;
  }

  times<T>(most: number, make: (index: number) => T): T[] {
    return Array.from({ length: this.roll(most + 1) }, (_, index) => make(index));
  }
}

const FIRST_DAY = '2026-12-07';

/** Some weeks of a Course, with records near each other so that they meet: that is where it errs. */
export function randomCourse(dice: Dice, number: number): RandomCourse {
  const id = uuid(number);
  const firstDay = addDays(FIRST_DAY, dice.roll(7));
  const near = () => addDays(firstDay, dice.roll(45));
  const today = near();
  const weekdays = () => ([1, 2, 3, 4, 5, 6, 7] as Weekday[]).filter(() => dice.oneIn(3));
  const scheduleDays = new Set([
    // Made on a device whose calendar is a day ahead.
    dice.oneIn(10) ? addDays(firstDay, 1) : firstDay,
    ...dice.times(2, near).filter((day) => day > addDays(firstDay, 1)),
  ]);
  const changes = new Map<string, LessonChange>();
  for (const change of dice.times(6, (index): LessonChange => {
    const scheduledDay = dice.oneIn(4) ? null : near();
    const cancelled = dice.oneIn(3);
    return {
      id:
        scheduledDay === null
          ? uuid(number * 1000 + index + 1_000_000)
          : lessonChangeId(id, scheduledDay),
      courseId: id,
      scheduledDay,
      day: scheduledDay !== null && dice.oneIn(3) ? scheduledDay : near(),
      cancelled,
      stillCounts: cancelled && dice.oneIn(2),
    };
  })) {
    changes.set(change.id, change);
  }
  return {
    id,
    today,
    records: {
      firstDay,
      finishedDay: dice.oneIn(6) ? near() : null,
      resumedDay: dice.oneIn(6) ? near() : null,
      alreadyPaid: dice.roll(8),
      dueAt: dice.oneIn(2) ? 'FIRST_UNPAID' : 'LAST_PAID',
      schedules: [...scheduleDays].map((appliesFrom) => ({ appliesFrom, weekdays: weekdays() })),
      breaks: dice.times(2, () => {
        const from = near();
        return { firstDay: from, lastDay: dice.oneIn(6) ? null : addDays(from, dice.roll(14)) };
      }),
      payments: dice.times(3, () => ({ lessons: 1 + dice.roll(5), paidDay: near() })),
      changes: [...changes.values()],
    },
  };
}

function uuid(number: number): string {
  return `00000000-0000-4000-8000-${number.toString(16).padStart(12, '0')}`;
}
