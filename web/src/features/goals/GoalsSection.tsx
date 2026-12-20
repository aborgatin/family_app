import { useTranslation } from 'react-i18next';
import { autoSaveMessages, GroupedSection, SwitchRow, useAutoSaveChoice } from '@/shared/ui';
import { useGoalsSwitch } from './useGoalsSwitch';

/** The switch row's `name`, which its footer messages refer to. */
const SWITCH_ROW = 'goalsEnabled';

/**
 * Settings «Цели и сферы»: the Member's Goals switch, saved at once, online only (S4 exception).
 * Turning it off asks nothing: it deletes nothing.
 */
export function GoalsSection() {
  const { t } = useTranslation();
  const { enabled, turn } = useGoalsSwitch();
  const toggle = useAutoSaveChoice({
    name: SWITCH_ROW,
    saved: enabled ?? false,
    save: turn,
    // The save failed, so `enabled` is still the choice before the tap: the one being left.
    offlineMessage: t(enabled === true ? 'goals.needsInternetToTurnOff' : 'goals.needsInternet'),
  });
  const failures = autoSaveMessages([toggle.failure]);
  const messages =
    failures.length > 0 ? failures : [{ text: t('goals.settingsAbout'), row: SWITCH_ROW }];
  return (
    <GroupedSection label={t('goals.title')} messages={messages}>
      <SwitchRow label={t('goals.title')} {...toggle.control} />
    </GroupedSection>
  );
}
