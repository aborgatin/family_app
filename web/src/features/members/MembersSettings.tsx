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
  type NavMenuItem,
  type SectionMessage,
} from '@/shared/ui';
import { useInviteMember, useInviteRows, useInvites } from './InvitesSettings';
import { useMembers, type MembersLoad } from './useMembers';

/**
 * The Members' part of Settings «Взрослые и дети»: the section «Взрослые» (the Members, then the
 * active Invites and «Новая ссылка») and «Пригласить взрослого» for the screen's «+» menu. All of
 * it is online-only by design (S4 exception).
 */
export function useMembersSettings(): { section: ReactNode; inviteItem: NavMenuItem } {
  const { t } = useTranslation();
  const { session } = useSession();
  const { load, retry } = useMembers();
  const invites = useInvites();
  const inviting = useInviteMember(invites.added);
  const inviteRows = useInviteRows(invites, inviting.revoked);

  return {
    section: (
      <MembersSection
        load={load}
        retry={retry}
        myId={session.member?.id}
        invitesLoading={inviteRows.loading}
        inviteRows={
          <>
            {inviteRows.rows}
            {inviting.newLinkRow}
          </>
        }
        inviteMessages={[...inviteRows.messages, ...inviting.messages]}
      />
    ),
    inviteItem: { label: t('members.invites.menu'), onSelect: inviting.invite },
  };
}

interface MembersSectionProps {
  load: MembersLoad;
  retry: () => void;
  myId: string | undefined;
  /** The Invites are still loading: one «Загрузка…» row after the Members stands for both. */
  invitesLoading: boolean;
  /** The active Invites and the link that couldn't be copied, after the Members. */
  inviteRows: ReactNode;
  inviteMessages: readonly SectionMessage[];
}

/**
 * «Взрослые»: a row per Member, not tappable; the own row says «(вы)». Then the active Invites
 * and «Новая ссылка».
 */
function MembersSection({
  load,
  retry,
  myId,
  invitesLoading,
  inviteRows,
  inviteMessages,
}: MembersSectionProps) {
  const { t } = useTranslation();
  const lines = useFooterLines();
  const failure = load.status === 'failed' && lines.failure(errorMessage(load.error), retry);
  const messages: SectionMessage[] = [];
  if (failure !== false) messages.push(failure);
  messages.push(...inviteMessages);
  if (messages.length === 0) messages.push({ text: t('members.invites.hint') });

  return (
    <GroupedSection header={t('settings.members')} messages={messages}>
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
      {load.status === 'loading' || invitesLoading ? <LoadingRow /> : inviteRows}
    </GroupedSection>
  );
}
