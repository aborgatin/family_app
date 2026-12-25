import { useTranslation } from 'react-i18next';
import { IconSquare, SwitchRow, useSwipeDebug } from '@/shared/ui';

/** «Отладка свайпов» on Settings: shows every swipe in numbers, on this device only. */
export function SwipeDebugRow() {
  const { t } = useTranslation();
  const { on, setOn } = useSwipeDebug();
  return (
    <SwitchRow
      name="swipeDebug"
      leading={<IconSquare icon="tools" color="orange" />}
      label={t('settings.swipeDebug')}
      value={on}
      onChange={setOn}
    />
  );
}
