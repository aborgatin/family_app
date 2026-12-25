// Offline-first sync (ADR-0003, spec #3; docs/architecture/frontend.md "Local store and sync").
// Features read and write synced data only through these; never Dexie or the sync API directly.
export { startSync, stopSync, requestSync, onSessionEnded } from './engine';
export { flushOutbox, onServer, stopSyncAndWipe } from './engine';
export { claimLocalStore, ownerCopy, saveOwnerCopy } from './localStore';
export {
  byId,
  usePulled,
  usePulledRows,
  useTablePulled,
  useRows,
  useRowsWith,
  useSyncedRows,
  upsertRow,
  upsertRows,
  writeRows,
  deleteRow,
  setMarked,
  type LocalLoad,
  type RowDelete,
  type RowExpect,
  type RowForget,
  type RowWrite,
} from './rows';
export {
  deferDelete,
  dropDeferredDelete,
  finishDelete,
  undoDelete,
  useDeferredDelete,
  useDeferredDeleteIds,
  type DeferredDelete,
} from './deferredDelete';
export { nameBasedId } from './nameBasedId';
export { useSaveRejection } from './saveRejection';
export type { Row, SyncedTable } from './localStore';
