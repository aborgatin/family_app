import i18n from 'i18next';
import { describe, expect, it } from 'vitest';
import '@/shared/i18n';
import { weekdaysText, type Weekday } from './weekdays';

const text = (days: readonly Weekday[]) => weekdaysText(i18n.t, days);

describe('weekdaysText', () => {
  it('writes the days short, in small letters, Monday first', () => {
    expect(text([5, 1, 3])).toBe('пн, ср, пт');
    expect(text([7])).toBe('вс');
  });

  it('is empty for no days', () => {
    expect(text([])).toBe('');
  });
});
