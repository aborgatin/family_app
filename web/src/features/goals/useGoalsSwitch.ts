import { useCallback } from 'react';
import { requestSync, usePulled, useRows } from '@/shared/sync';
import { turnGoals } from './goalsApi';

/** The Member's `goals_profile` row (the pull brings only their own). */
interface GoalsProfile {
  id: string;
  memberId: string;
  enabled: boolean;
}

/**
 * The Member's Goals switch (GLOSSARY «Цели и сферы»): `enabled` from the local store (`undefined`
 * until the first local read, and with no row until the store's first pull; `false` while they
 * never turned it on), and `turn(enabled)`, which changes it on the server (online only; rejects
 * with the `ApiError`) and then pulls the row.
 */
export function useGoalsSwitch() {
  const rows = useRows('goals_profile') as GoalsProfile[] | undefined;
  const pulled = usePulled();
  const enabled = switchedOn(rows, pulled);
  const turn = useCallback(async (value: boolean) => {
    const turned = await turnGoals(value);
    requestSync();
    return turned;
  }, []);
  return { enabled, turn };
}

/** Whether the switch is on, or `undefined` while that can't be told yet. */
function switchedOn(
  rows: GoalsProfile[] | undefined,
  pulled: boolean | undefined,
): boolean | undefined {
  if (rows === undefined) return undefined;
  if (rows.length > 0) return rows.some((profile) => profile.enabled);
  // No row: never turned on, once a pull has come (before it, the row may not have arrived yet).
  return pulled === true ? false : undefined;
}
