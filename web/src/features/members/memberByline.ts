import { shortDay } from '@/shared/dates';
import type { FamilyMember } from './useFamilyMembers';

/** What a «Добавила Даша, 12 нояб.» line needs: `t(key, byline)`, which takes no interface. */
export type MemberByline = {
  name: string;
  day: string;
  /** The Member's Grammatical gender; none: the neutral wording. */
  context?: 'masculine' | 'feminine';
};

/**
 * Who did something and when, for a «Добавила Даша, 12 нояб.» line: the Member's name, the day,
 * and their Grammatical gender as the i18n `context`. `undefined` while who or when isn't known on
 * this device.
 */
export function memberByline(
  members: ReadonlyMap<string, FamilyMember> | undefined,
  memberId: string | null | undefined,
  at: string | null | undefined,
): MemberByline | undefined {
  const member = memberId == null ? undefined : members?.get(memberId);
  if (member === undefined || at == null) return undefined;
  const context = member.grammaticalGender?.toLowerCase() as MemberByline['context'];
  return {
    name: member.displayName,
    day: shortDay(new Date(at), new Date()),
    ...(context !== undefined && { context }),
  };
}
