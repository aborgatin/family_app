import { vi } from 'vitest';
import type { SyncedTable } from '@/shared/sync';

/**
 * The device's store fails every read of the whole `table`, until `vi.restoreAllMocks()`. Returns
 * the spy on those reads.
 */
export function makeUnreadable(table: SyncedTable) {
  const getAll = Reflect.get<IDBObjectStore, 'getAll'>(IDBObjectStore.prototype, 'getAll');
  return vi.spyOn(IDBObjectStore.prototype, 'getAll').mockImplementation(function (
    this: IDBObjectStore,
    ...args
  ) {
    if (this.name === table) throw new DOMException('Broken', 'UnknownError');
    return getAll.apply(this, args);
  });
}
