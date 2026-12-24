import { useEffect, useMemo } from 'react';
import {
  deferDelete,
  dropDeferredDelete,
  finishDelete,
  undoDelete,
  useDeferredDelete,
  useDeferredDeleteIds,
  useSyncedRows,
  type LocalLoad,
} from '@/shared/sync';
import type { List } from './listTypes';

export type ListsLoad = LocalLoad<List>;

/**
 * Every List the Member may see (the pull never brings the other Member's Private Lists) and the
 * way to change them: the only data access of this feature. It reads the local store and writes
 * through the Outbox (S4), so it works the same offline. `save(id, fields)` creates a List (`id`
 * from `newListId()`, all of name, kind and Visibility) or sets the given fields, sending only
 * those that differ from the local row. A List being deleted (`deleteList`) is left out from the
 * start, so whoever reads its Items goes by these Lists.
 */
export function useLists() {
  const { load: stored, save } = useSyncedRows<List>('list', inOrder);
  const deletedIds = useDeferredDeleteIds();
  const load = useMemo<ListsLoad>(
    () =>
      stored.status === 'loading'
        ? stored
        : { ...stored, value: stored.value.filter(({ id }) => !deletedIds.has(id)) },
    [stored, deletedIds],
  );
  return { load, save };
}

/**
 * Deletes the List: at once for the Member, through the Outbox once it can no longer be undone
 * (`useDeletedList`). The server deletes its Items with it.
 */
export function deleteList({ id, name }: Pick<List, 'id' | 'name'>): void {
  deferDelete({ table: 'list', id, name });
}

/**
 * The List just deleted while that can be undone, `undo()` and `finish()` (delete it now), for
 * `DeletedListToast`. Unmounting drops the delete: the List stays.
 */
export function useDeletedList() {
  useEffect(() => dropDeferredDelete, []);
  return { deleted: useDeferredDelete(), undo: undoDelete, finish: finishDelete };
}

/** Lists are created with an id the client generates (S3). */
export function newListId(): string {
  return crypto.randomUUID();
}

/** Names compare the Russian way («ё» with «е»), as Children's do. */
const byName = new Intl.Collator('ru');

/** By name, ties by id (spec #3, Home). */
function inOrder(lists: List[]): List[] {
  return [...lists].sort(
    (a, b) => byName.compare(a.name, b.name) || (a.id < b.id ? -1 : a.id > b.id ? 1 : 0),
  );
}
