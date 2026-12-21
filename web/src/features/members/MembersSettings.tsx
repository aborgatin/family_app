import { useTranslation } from 'react-i18next';
import { useSession } from '@/features/auth';
import { errorMessage } from '@/shared/api';
import type { ReactNode } from 'react';
import {
  Initials,
  GroupedSection,
  ListRow,
  LoadingRow,
  useFooterLines,
  type SectionMessage,
} from '@/shared/ui';
import { InvitesSection, useInviteMember, useInvites } from './InvitesSettings';
import { useMembers, type MembersLoad } from './useMembers';

/**
 * The Members' sections of Settings «Взрослые и дети»: «Взрослые» and the Invites. All of it is
 * online-only by design (S4 exception).
 */
export function MembersSettings() {
  const { session } = useSession();
  const { load, retry } = useMembers();
  const me = session.member;
  const invites = useInvites();
  const inviting = useInviteMember(invites.added);

  return (
    <>
      <MembersSection
        load={load}
        retry={retry}
        myId={me?.id}
        inviteRows={inviting.rows}
        inviteMessages={inviting.messages}
      />
      <InvitesSection invites={invites} onRevoked={inviting.revoked} />
    </>
  );
}

interface MembersSectionProps {
  load: MembersLoad;
  retry: () => void;
  myId: string | undefined;
  /** «Пригласить взрослого…» (and the link it couldn't copy), after the Members. */
  inviteRows: ReactNode;
  inviteMessages: readonly SectionMessage[];
}

/**
 * «Взрослые»: a row per Member, not tappable; the own row says «(вы)». Then «Пригласить
 * взрослого…».
 */
function MembersSection({ load, retry, myId, inviteRows, inviteMessages }: MembersSectionProps) {
  const { t } = useTranslation();
  const lines = useFooterLines();
  const failure = load.status === 'failed' && lines.failure(errorMessage(load.error), retry);
  const messages: SectionMessage[] = [];
  if (failure !== false) messages.push(failure);
  messages.push(...inviteMessages);
  if (messages.length === 0) messages.push({ text: t('members.invites.hint') });

  return (
    <GroupedSection header={t('settings.members')} messages={messages}>
      {load.status === 'loading' && <LoadingRow />}
      {load.status === 'ready' &&
        load.value.map((member) => (
          <ListRow
            key={member.id}
            leading={<Initials name={member.displayName} />}
            title={
              member.id === myId
                ? t('members.me', { name: member.displayName })
                : member.displayName
            }
            subtitle={member.email}
          />
        ))}
      {inviteRows}
    </GroupedSection>
  );
}
