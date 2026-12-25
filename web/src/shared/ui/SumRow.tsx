import { useTranslation } from 'react-i18next';
import { CURRENCIES, type Currency } from '@/shared/numbers';
import { InputRow } from './InputRow';
import { SelectPill } from './SelectPill';

interface SumRowProps {
  /** Already translated; shown inline at the left of the row («Сумма»). */
  label: string;
  /** Names the row for the group footer's messages (`SectionMessage.row`). */
  name: string;
  /** The sum as typed, with a decimal comma or point: read it with `parseDecimal`. */
  value: string;
  onChange: (value: string) => void;
  currency: Currency;
  onCurrencyChange: (currency: Currency) => void;
}

/**
 * An optional sum of money as a row of a GroupedSection: a decimal field reading «необязательно»
 * while empty, and once something is typed the choice of € or ₽ at its right.
 */
export function SumRow({ label, name, value, onChange, currency, onCurrencyChange }: SumRowProps) {
  const { t } = useTranslation();
  return (
    <InputRow
      label={label}
      name={name}
      value={value}
      onChange={onChange}
      inputMode="decimal"
      autoComplete="off"
      placeholder={t('ui.sum.optional')}
      // `null`, not `undefined`: the field stays the same element, so typing keeps its focus.
      trailing={
        value === '' ? null : (
          // The field takes the rest of the row, not the room of the sign.
          <span className="flex shrink-0">
            <SelectPill
              aria-label={t('ui.sum.currency')}
              options={CURRENCIES.map((code) => ({
                value: code,
                label: t(`ui.sum.currencies.${code}`),
              }))}
              value={currency}
              onChange={onCurrencyChange}
            />
          </span>
        )
      }
    />
  );
}
