import { useCallback, useMemo } from 'react';
import { useTranslation } from 'react-i18next';
import { deleteRow, upsertRow, useRows } from '@/shared/sync';
import type { NavMenuItem } from '@/shared/ui';
import { useGoalLists } from './useGoalLists';

/** A Pin row on the local store: the pull brings only the Member's own. */
interface Pin {
  id: string;
  listId: string;
}

/** A new Pin's id, made on the client (S3). */
export function newPinId(): string {
  return crypto.randomUUID();
}

/**
 * The ids of the Lists the Member pinned to Home (spec #13 "Pin"), from the local store;
 * `undefined` until the first local read. A Pin may name a List this device does not have (made
 * Private by the other Member): whoever shows the Pins leaves those out.
 */
export function usePinnedListIds(): ReadonlySet<string> | undefined {
  const rows = useRows('pin') as Pin[] | undefined;
  return useMemo(
    () => (rows === undefined ? undefined : new Set(rows.map((pin) => pin.listId))),
    [rows],
  );
}

/** Pins a List just created, which has no Pin yet, under an id from `newPinId()`. */
export async function pinNewList(pinId: string, listId: string): Promise<void> {
  await upsertRow('pin', pinId, { listId });
}

/**
 * The Member's Pin of the List: the only data access for it besides `usePinnedListIds` and
 * `pinNewList`. It reads
 * the local store and writes through the Outbox (S4), so it works the same offline. `undefined`
 * until the first local read; then `setPinned(true)` creates a Pin under a new id unless the List
 * has one, and `setPinned(false)` deletes every Pin of the List (two devices pinning offline make
 * two).
 */
export function usePin(
  listId: string | undefined,
): { pinned: boolean; setPinned: (value: boolean) => Promise<void> } | undefined {
  const rows = useRows('pin') as Pin[] | undefined;
  const pins = useMemo(() => rows?.filter((row) => row.listId === listId), [rows, listId]);
  const setPinned = useCallback(
    async (value: boolean) => {
      if (pins === undefined || listId === undefined) return;
      if (value) {
        if (pins.length === 0) await upsertRow('pin', newPinId(), { listId });
        return;
      }
      for (const pin of pins) await deleteRow('pin', pin.id);
    },
    [listId, pins],
  );
  return pins === undefined || listId === undefined
    ? undefined
    : { pinned: pins.length > 0, setPinned };
}

/**
 * The «⋯» entry pinning the List to Home, «Закрепить на главной», or on a pinned List «Открепить
 * от главной»; applied at once. `undefined` until the Pins are read, or without a List.
 */
export function usePinMenuItem(listId: string | undefined): NavMenuItem | undefined {
  const { t } = useTranslation();
  const pin = usePin(listId);
  if (pin === undefined) return undefined;
  return {
    label: t(pin.pinned ? 'lists.pin.unpin' : 'lists.pin.pin'),
    onSelect: () => {
      void pin.setPinned(!pin.pinned);
    },
  };
}

/**
 * `usePinMenuItem` for a Goal's Goal list, on its Goal page (which stands for the List screen);
 * `undefined` for a Goal without one.
 */
export function useGoalPinMenuItem(goalId: string | undefined): NavMenuItem | undefined {
  const list = useGoalLists()?.get(goalId ?? '');
  return usePinMenuItem(list?.id);
}
