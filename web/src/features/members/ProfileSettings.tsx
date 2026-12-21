import { useCallback } from 'react';
import { useTranslation } from 'react-i18next';
import {
  GrammaticalGenderRow,
  useSession,
  type GrammaticalGender,
  type Member,
} from '@/features/auth';
import {
  autoSaveMessages,
  GroupedSection,
  InputRow,
  ListRow,
  useAutoSaveChoice,
  useAutoSaveText,
} from '@/shared/ui';
import { updateProfile } from './membersApi';
import { PASSWORD_PATH, usePasswordJustChanged } from './PasswordPage';

/**
 * The groups of Settings «Профиль» (spec #222) above «Выйти»: the logged-in Member's display name
 * (auto-saved on blur or Enter) and «Пол» (saved on tap), each change sending only its own field;
 * then «Изменить пароль ›», with «Пароль изменён» under it after a change. Online-only (S4
 * exception).
 */
export function ProfileSettings() {
  const { session, memberChanged } = useSession();
  const member = session.member;
  if (member === null) return null;
  return <ProfileGroups member={member} onSaved={memberChanged} />;
}

interface ProfileGroupsProps {
  member: Member;
  onSaved: (member: Member) => void;
}

function ProfileGroups({ member, onSaved }: ProfileGroupsProps) {
  const { t } = useTranslation();

  const saveName = useCallback(
    async (displayName: string) => {
      const updated = await updateProfile({ displayName });
      onSaved(updated);
      return updated.displayName;
    },
    [onSaved],
  );
  const name = useAutoSaveText({
    name: 'displayName',
    saved: member.displayName,
    save: saveName,
    required: true,
  });

  const saveGrammaticalGender = useCallback(
    async (grammaticalGender: GrammaticalGender) => {
      const updated = await updateProfile({ grammaticalGender });
      onSaved(updated);
      return updated.grammaticalGender;
    },
    [onSaved],
  );
  const grammaticalGender = useAutoSaveChoice({
    name: 'grammaticalGender',
    saved: member.grammaticalGender,
    save: saveGrammaticalGender,
  });

  const passwordChanged = usePasswordJustChanged();

  return (
    <>
      <GroupedSection
        label={t('settings.profile.title')}
        messages={autoSaveMessages([name.failure, grammaticalGender.failure])}
      >
        <InputRow label={t('members.profile.displayName')} autoComplete="name" {...name.input} />
        <GrammaticalGenderRow {...grammaticalGender.control} />
      </GroupedSection>
      <GroupedSection
        label={t('members.password.title')}
        messages={[passwordChanged && { text: t('members.password.changed'), announce: true }]}
      >
        <ListRow title={t('members.password.title')} to={PASSWORD_PATH} />
      </GroupedSection>
    </>
  );
}
