import type { Member } from '@/features/auth';
import { useLoad, type Load } from '@/shared/load';
import { fetchMembers } from './membersApi';

export type MembersLoad = Load<Member[]>;

/**
 * The Family's Members, loaded from the server each time «Взрослые и дети» opens (online-only, S4
 * exception).
 */
export function useMembers() {
  const { load, retry } = useLoad(fetchMembers);
  return { load, retry };
}
