import { useCallback } from 'react';
import { useTranslation } from 'react-i18next';
import { useSession } from '@/features/auth';
import { updateProfile } from '@/features/members';
import { autoSaveMessages, GroupedSection, SwitchRow, useAutoSaveChoice } from '@/shared/ui';

/** The switch row's `name`, which its footer messages refer to. */
const SWITCH_ROW = 'developer';

/**
 * The Member's New Ideas switch (shown as «Разработчик» until #225) on Settings «Уведомления» (since spec #222, ticket
 * #223), saved at once, online only (S4 exception), as the Notifications switch is.
 */
export function NewIdeasSection() {
  const { t } = useTranslation();
  const { session, memberChanged } = useSession();
  const enabled = session.member?.developer ?? false;

  const save = useCallback(
    async (value: boolean) => {
      const updated = await updateProfile({ developer: value });
      memberChanged(updated);
      return updated.developer;
    },
    [memberChanged],
  );
  const toggle = useAutoSaveChoice({
    name: SWITCH_ROW,
    saved: enabled,
    save,
    // The save failed, so `enabled` is still the choice before the tap: the one being left.
    offlineMessage: t(enabled ? 'ideas.needsInternetToTurnOff' : 'ideas.needsInternet'),
  });

  const failures = autoSaveMessages([toggle.failure]);
  return (
    <GroupedSection
      header={t('ideas.title')}
      messages={
        failures.length > 0 ? failures : [{ text: t('ideas.developerAbout'), row: SWITCH_ROW }]
      }
    >
      <SwitchRow label={t('ideas.developer')} {...toggle.control} />
    </GroupedSection>
  );
}
