import { useCallback } from 'react';
import { requestSync, useRows } from '@/shared/sync';
import { turnGoals } from './goalsApi';

/** The Member's `goals_profile` row (the pull brings only their own). */
interface GoalsProfile {
  id: string;
  memberId: string;
  enabled: boolean;
}

/**
 * The Member's Goals switch (GLOSSARY «Цели и сферы»): `enabled` from the local store (`undefined`
 * until the first local read; `false` while they never turned it on), and `turn(enabled)`, which
 * changes it on the server (online only; rejects with the `ApiError`) and then pulls the row.
 */
export function useGoalsSwitch() {
  const rows = useRows('goals_profile') as GoalsProfile[] | undefined;
  const enabled = rows === undefined ? undefined : rows.some((profile) => profile.enabled);
  const turn = useCallback(async (value: boolean) => {
    const turned = await turnGoals(value);
    requestSync();
    return turned;
  }, []);
  return { enabled, turn };
}
