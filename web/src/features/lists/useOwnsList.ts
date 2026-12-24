import { useSession } from '@/features/auth';
import type { List } from './listTypes';

/**
 * Whether the Member is the List's Owner, who alone may delete it or change its Visibility (the
 * server enforces both). Until the pull after creating it, a List has no Owner yet: only its
 * creator has it, so it counts as the Member's own.
 */
export function useOwnsList(list: List | undefined): boolean {
  const { session } = useSession();
  return list !== undefined && (list.ownerId === undefined || list.ownerId === session.member?.id);
}
