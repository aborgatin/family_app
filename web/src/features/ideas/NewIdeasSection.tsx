import { useCallback } from 'react';
import { useTranslation } from 'react-i18next';
import { useSession } from '@/features/auth';
import { updateProfile } from '@/features/members';
import { autoSaveMessages, GroupedSection, SwitchRow, useAutoSaveChoice } from '@/shared/ui';

/** The switch row's `name`, which its footer messages refer to. */
const SWITCH_ROW = 'newIdeas';

/**
 * The Member's New Ideas switch «Новые идеи» (stored as `member.developer`), in a group of its own
 * under the Notifications switch on Settings «Уведомления» (spec #222, tickets #223, #225): saved
 * at once, online only (S4 exception), as the Notifications switch is. While the Member's
 * Notifications are off it can't be changed, since no Idea would reach them, and keeps its position.
 */
export function NewIdeasSection() {
  const { t } = useTranslation();
  const { session, memberChanged } = useSession();
  const enabled = session.member?.developer ?? false;
  const notificationsOn = session.member?.notificationsEnabled ?? false;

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
  const hint = notificationsOn ? t('ideas.newIdeasAbout') : t('ideas.newIdeasNeedNotifications');
  return (
    <GroupedSection
      label={t('ideas.newIdeas')}
      messages={failures.length > 0 ? failures : [{ text: hint, row: SWITCH_ROW }]}
    >
      <SwitchRow label={t('ideas.newIdeas')} {...toggle.control} disabled={!notificationsOn} />
    </GroupedSection>
  );
}
