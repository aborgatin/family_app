import { render, screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { useState } from 'react';
import { describe, expect, it } from 'vitest';
import '@/shared/i18n';
import { formatMoney, parseDecimal, type Currency } from '@/shared/numbers';
import { GroupedSection, type SectionMessage } from './GroupedSection';
import { SumRow } from './SumRow';

/** The row as a form uses it, with the sum it would save written under it. */
function Price({ messages }: { messages?: readonly SectionMessage[] }) {
  const [text, setText] = useState('');
  const [currency, setCurrency] = useState<Currency>('EUR');
  const sum = parseDecimal(text);
  return (
    <GroupedSection header="Обычно платим" messages={messages}>
      <SumRow
        label="Сумма"
        name="sum"
        value={text}
        onChange={setText}
        currency={currency}
        onCurrencyChange={setCurrency}
      />
      <output>{sum === undefined ? 'без суммы' : formatMoney(sum, currency)}</output>
    </GroupedSection>
  );
}

const field = () => screen.getByRole('textbox', { name: 'Сумма' });

describe('SumRow', () => {
  it('reads «необязательно» while empty, with no currency to choose', () => {
    render(<Price />);
    expect(field()).toHaveValue('');
    expect(field()).toHaveAttribute('placeholder', 'необязательно');
    expect(screen.queryByRole('combobox')).not.toBeInTheDocument();
    expect(screen.getByRole('status')).toHaveTextContent('без суммы');
  });

  it.each(['99,5', '99.5'])(
    'takes a decimal sum typed as %s, and keeps it as typed',
    async (text) => {
      const user = userEvent.setup();
      render(<Price />);
      expect(field()).toHaveAttribute('inputmode', 'decimal');

      await user.type(field(), text);
      expect(field()).toHaveValue(text);
      expect(screen.getByRole('status')).toHaveTextContent('99,50 €');
    },
  );

  it('chooses € or ₽, and keeps the choice while the sum is typed anew', async () => {
    const user = userEvent.setup();
    render(<Price />);

    await user.type(field(), '12500');
    const currency = screen.getByRole('combobox', { name: 'Валюта' });
    expect(currency).toHaveDisplayValue('€');
    expect([...currency.children].map((option) => option.textContent)).toEqual(['€', '₽']);
    await user.selectOptions(currency, '₽');
    expect(screen.getByRole('status')).toHaveTextContent('12 500 ₽');

    await user.clear(field());
    expect(screen.queryByRole('combobox')).not.toBeInTheDocument();
    await user.type(field(), '900');
    expect(screen.getByRole('combobox', { name: 'Валюта' })).toHaveDisplayValue('₽');
  });

  it('marks the sum invalid and describes it by an error about the row', () => {
    render(<Price messages={[{ text: 'Введите сумму больше нуля', tone: 'error', row: 'sum' }]} />);
    expect(field()).toBeInvalid();
    expect(field()).toHaveAccessibleDescription('Введите сумму больше нуля');
  });
});
