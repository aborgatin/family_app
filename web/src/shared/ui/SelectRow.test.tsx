import { render, screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { useState } from 'react';
import { describe, expect, it } from 'vitest';
import { GroupedSection, type SectionMessage } from './GroupedSection';
import { SelectRow } from './SelectRow';

const DAYS = [
  { value: 'first', label: 'Первый день' },
  { value: 'last', label: 'Последний день' },
] as const;

function Reminder({
  disabled,
  messages,
}: {
  disabled?: boolean;
  messages?: readonly SectionMessage[];
}) {
  const [day, setDay] = useState<'first' | 'last'>('first');
  return (
    <GroupedSection messages={messages}>
      <SelectRow
        label="Напоминать"
        name="day"
        options={DAYS}
        value={day}
        onChange={setDay}
        disabled={disabled}
      />
      <output>{day}</output>
    </GroupedSection>
  );
}

const select = () => screen.getByRole('combobox', { name: 'Напоминать' });

describe('SelectRow', () => {
  it('shows the current choice, named by its label, and hands back another one', async () => {
    const user = userEvent.setup();
    render(<Reminder />);
    expect(select()).toHaveDisplayValue('Первый день');

    await user.selectOptions(select(), 'Последний день');
    expect(select()).toHaveDisplayValue('Последний день');
    expect(screen.getByRole('status')).toHaveTextContent('last');
  });

  it("can't be chosen while disabled", () => {
    render(<Reminder disabled />);
    expect(select()).toBeDisabled();
  });

  it('is invalid and described by an error about the row', () => {
    render(<Reminder messages={[{ text: 'Выберите день', tone: 'error', row: 'day' }]} />);
    expect(select()).toBeInvalid();
    expect(select()).toHaveAccessibleDescription('Выберите день');
  });
});
