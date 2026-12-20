import { useCallback, useState } from 'react';
import { useTranslation } from 'react-i18next';
import { useSession } from '@/features/auth';
import { updateProfile } from '@/features/members';
import {
  autoSaveMessages,
  GroupedSection,
  ListRow,
  SwitchRow,
  useAutoSaveChoice,
  type SectionMessage,
} from '@/shared/ui';
import { useNewIdeaSheet } from './NewIdeaSheet';

/** The switch row's `name`, which its footer messages refer to. */
const SWITCH_ROW = 'developer';

/**
 * Settings «Идеи»: «Предложить идею» opens «Новая идея» over Settings, which stays once it is
 * sent and says where the Idea went; and the Member's Developer switch «Разработчик», saved at
 * once, online only (S4 exception), as the Notifications switch is.
 */
export function IdeasSection() {
  const { t } = useTranslation();
  const { session, memberChanged } = useSession();
  const member = session.member;
  const enabled = member?.developer ?? false;
  const [sent, setSent] = useState(false);
  const newIdea = useNewIdeaSheet(
    useCallback(() => {
      setSent(true);
    }, []),
  );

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
  const messages: (SectionMessage | false)[] =
    failures.length > 0
      ? failures
      : [
          sent && { text: t('ideas.sent'), announce: true },
          { text: t('ideas.developerAbout'), row: SWITCH_ROW },
        ];

  return (
    <>
      <GroupedSection header={t('ideas.title')} messages={messages}>
        <ListRow title={t('ideas.suggest')} accent onClick={newIdea.open} />
        <SwitchRow label={t('ideas.developer')} {...toggle.control} />
      </GroupedSection>
      {newIdea.sheet}
    </>
  );
}
