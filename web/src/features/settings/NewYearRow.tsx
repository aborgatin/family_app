import { useTranslation } from 'react-i18next';
import { IconSquare, SwitchRow } from '@/shared/ui';
import { useNewYearMode } from './newYear';

/**
 * «Новогодний режим» on Settings: whether Home is dressed for New Year on this device. Turns on and
 * off by itself with the season (`useNewYearMode`); nothing goes to the server.
 */
export function NewYearRow() {
  const { t } = useTranslation();
  const { on, setOn } = useNewYearMode();
  return (
    <SwitchRow
      name="newYear"
      leading={<IconSquare icon="tree" color="green" />}
      label={t('settings.appearance.newYear')}
      value={on}
      onChange={setOn}
    />
  );
}
