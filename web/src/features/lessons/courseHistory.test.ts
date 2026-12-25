import { expect, it } from 'vitest';
import { breakRow } from '@/test/lessons';
import { courseHistory } from './courseHistory';

// Its order on a Course's screen: breaks.test.tsx, payments.test.tsx. Here what no screen can show:
// the local store happens to give rows by id.

it('has two Breaks with one last day in the order of their ids, however they are given', () => {
  const first = { ...breakRow('course', '2026-12-13'), lastDay: '2026-12-20' };
  const second = { ...breakRow('course', '2026-12-19'), lastDay: '2026-12-20' };

  for (const given of [
    [first, second],
    [second, first],
  ]) {
    expect(courseHistory([], [], given)).toEqual([
      { kind: 'break', day: '2026-12-20', ended: first },
      { kind: 'break', day: '2026-12-20', ended: second },
    ]);
  }
});
