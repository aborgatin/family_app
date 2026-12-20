import { api } from '@/shared/api';

// The Goals switch is online-only by design (S4 exception), like the Notifications switch: it
// calls REST directly. The `goals_profile` row it writes comes back through the pull.

/** Turns the Member's Goals switch on or off; resolves with whether it is on. Idempotent. */
export async function turnGoals(enabled: boolean): Promise<boolean> {
  const answer = await api.put<{ enabled: boolean }>('/api/goals/switch', { enabled });
  return answer.enabled;
}
