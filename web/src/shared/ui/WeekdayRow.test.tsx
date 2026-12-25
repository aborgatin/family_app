import { render, screen, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { useState } from 'react';
import { describe, expect, it } from 'vitest';
import '@/shared/i18n';
import { GroupedSection, type SectionMessage } from './GroupedSection';
import { WeekdayRow } from './WeekdayRow';
import type { Weekday } from './weekdays';

function Schedule({
  chosen = [],
  messages,
}: {
  chosen?: readonly Weekday[];
  messages?: readonly SectionMessage[];
}) {
  const [weekdays, setWeekdays] = useState(chosen);
  return (
    <GroupedSection header="Расписание" messages={messages}>
      <WeekdayRow label="Дни недели" name="weekdays" value={weekdays} onChange={setWeekdays} />
      <output>{weekdays.join(' ')}</output>
    </GroupedSection>
  );
}

const group = () => screen.getByRole('group', { name: 'Дни недели' });
const day = (name: string) => within(group()).getByRole('button', { name });
const pressed = () =>
  within(group())
    .queryAllByRole('button', { pressed: true })
    .map((button) => button.textContent);

describe('WeekdayRow', () => {
  it('shows Monday to Sunday, each named in full, none chosen', () => {
    render(<Schedule />);
    const days = within(group()).getAllByRole('button', { pressed: false });
    expect(days.map((button) => button.textContent)).toEqual([
      'Пн',
      'Вт',
      'Ср',
      'Чт',
      'Пт',
      'Сб',
      'Вс',
    ]);
    for (const [index, name] of [
      'Понедельник',
      'Вторник',
      'Среда',
      'Четверг',
      'Пятница',
      'Суббота',
      'Воскресенье',
    ].entries()) {
      expect(days[index]).toHaveAccessibleName(name);
    }
  });

  it('chooses any number of days, given Monday first, down to none again', async () => {
    const user = userEvent.setup();
    render(<Schedule />);

    await user.click(day('Пятница'));
    await user.click(day('Понедельник'));
    await user.click(day('Среда'));
    expect(pressed()).toEqual(['Пн', 'Ср', 'Пт']);
    expect(screen.getByRole('status')).toHaveTextContent('1 3 5');

    await user.click(day('Среда'));
    expect(pressed()).toEqual(['Пн', 'Пт']);
    await user.click(day('Понедельник'));
    await user.click(day('Пятница'));
    expect(pressed()).toEqual([]);
  });

  it('works by keyboard: Tab to each day, Space or Enter to choose it', async () => {
    const user = userEvent.setup();
    render(<Schedule chosen={[1]} />);

    await user.tab();
    expect(day('Понедельник')).toHaveFocus();
    await user.keyboard(' ');
    await user.tab();
    await user.keyboard('{Enter}');
    expect(pressed()).toEqual(['Вт']);
  });

  it('is described by a footer line about it', () => {
    render(<Schedule messages={[{ text: 'Со следующей недели', row: 'weekdays' }]} />);
    expect(group()).toHaveAccessibleDescription('Со следующей недели');
  });
});
