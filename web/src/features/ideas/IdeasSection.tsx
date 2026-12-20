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
import { NewIdeaSheet } from './NewIdeaSheet';
import { newIdeaId, useIdeas } from './useIdeas';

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
  const ideas = useIdeas();
  // The open sheet's new Idea id, made once per opening.
  const [newId, setNewId] = useState<string>();
  const [sent, setSent] = useState(false);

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
        <ListRow
          title={t('ideas.suggest')}
          accent
          onClick={() => {
            setNewId(newIdeaId());
          }}
        />
        <SwitchRow label={t('ideas.developer')} {...toggle.control} />
      </GroupedSection>
      {newId !== undefined && member !== null && (
        <NewIdeaSheet
          key={newId}
          id={newId}
          add={async (id, title, details) => {
            await ideas.add(id, member.id, title, details);
            setSent(true);
          }}
          onClose={() => {
            setNewId(undefined);
          }}
        />
      )}
    </>
  );
}
