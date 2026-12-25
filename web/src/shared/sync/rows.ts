import { liveQuery } from 'dexie';
import { useCallback, useEffect, useMemo, useState } from 'react';
import { requestSync } from './engine';
import { dismissSaveRejection } from './saveRejection';
import {
  applyLocally,
  applyRecords,
  localStore,
  storedVersion,
  storedVersionCovers,
  type Operation,
  type Row,
  type SyncedTable,
} from './localStore';

/*
 * What features use to read and write synced data (S4). A write changes the local store at once
 * and appends an Outbox operation in the same transaction; the sync engine sends it when it can.
 */

/**
 * Every local row of `table`, kept up to date as the store changes (local writes and pulls);
 * `undefined` until the first read. The rows are in no particular order: sort them in the feature,
 * and give them the feature's type there (`rows as Child[]`): the store holds what the pull sent.
 * `ifUnreadable`: what to give when the first read fails, for a screen that can do without them;
 * else they stay `undefined`. The same array at every render.
 */
export function useRows(table: SyncedTable, ifUnreadable?: Row[]): Row[] | undefined {
  const [rows, setRows] = useState<Row[]>();
  useEffect(() => {
    const subscription = liveQuery(() => localStore.rows(table).toArray()).subscribe({
      next: (value) => {
        setRows(value);
      },
      error: () => {
        setRows((read) => read ?? ifUnreadable);
      },
    });
    return () => {
      subscription.unsubscribe();
    };
  }, [table, ifUnreadable]);
  return rows;
}

/**
 * `useRows`, only those whose `key`, an index of the table, is `value`: for rows too large to read
 * them all for one (a Link's Kept page).
 */
export function useRowsWith(table: SyncedTable, key: string, value: string): Row[] | undefined {
  const [read, setRead] = useState<{ value: string; rows: Row[] }>();
  useEffect(() => {
    const subscription = liveQuery(() =>
      localStore.rows(table).where(key).equals(value).toArray(),
    ).subscribe({
      next: (rows) => {
        setRead({ value, rows });
      },
    });
    return () => {
      subscription.unsubscribe();
    };
  }, [table, key, value]);
  // Another one's rows aren't this one's, until its own are read.
  return read?.value === value ? read.rows : undefined;
}

/**
 * Whether the store has had a pull (its stored Version is above 0), kept up to date; `undefined`
 * until the first read. Before it, a row missing from the store may just not have arrived yet (a
 * screen opened by its address on a device that hasn't synced).
 */
export function usePulled(): boolean | undefined {
  const [pulled, setPulled] = useState<boolean>();
  useEffect(() => {
    const subscription = liveQuery(storedVersion).subscribe({
      next: (version) => {
        setPulled(version > 0);
      },
    });
    return () => {
      subscription.unsubscribe();
    };
  }, []);
  return pulled;
}

/**
 * Whether a pull has brought `table`'s rows, kept up to date; `undefined` until the first read.
 * Unlike `usePulled`, also `false` just after an update of the app adds the table, until the full
 * pull that follows: for a screen whose writes depend on every row (an order).
 */
export function useTablePulled(table: SyncedTable): boolean | undefined {
  const [pulled, setPulled] = useState<boolean>();
  useEffect(() => {
    const subscription = liveQuery(() => storedVersionCovers(table)).subscribe({
      next: setPulled,
    });
    return () => {
      subscription.unsubscribe();
    };
  }, [table]);
  return pulled;
}

/**
 * Every local row of `table` once a pull has brought them, kept up to date; `undefined` before. Both
 * are read together, so rows that are only still to come never look like deleted ones: for dropping
 * what belongs to rows that are gone.
 */
export function usePulledRows(table: SyncedTable): Row[] | undefined {
  const [rows, setRows] = useState<Row[]>();
  useEffect(() => {
    // Both begin at once: Dexie may not see what is read after an `await`, and then wouldn't tell of
    // a change to it (a row deleted here).
    const subscription = liveQuery(() =>
      localStore.transaction('r', [localStore.meta, localStore.rows(table)], () =>
        Promise.all([storedVersionCovers(table), localStore.rows(table).toArray()]),
      ),
    ).subscribe({
      next: ([covered, all]) => {
        setRows(covered ? all : undefined);
      },
    });
    return () => {
      subscription.unsubscribe();
    };
  }, [table]);
  return rows;
}

/** The last tie-break of a synced table's order: by id, so every device agrees. */
export function byId(a: { id: string }, b: { id: string }): number {
  return a.id < b.id ? -1 : a.id > b.id ? 1 : 0;
}

/** The rows of a synced table in the feature's order: `loading` until the first local read. */
export type LocalLoad<T> = { status: 'loading' } | { status: 'ready'; value: T[] };

/**
 * A synced table as a feature's data hook uses it: `load` (every local row, sorted by `inOrder`,
 * a function that stays the same between renders), `save(id, fields)` (`upsertRow`) and
 * `remove(id)` (`deleteRow`). Works the same offline; a rejected change shows app-wide.
 */
export function useSyncedRows<T extends { id: string }>(
  table: SyncedTable,
  inOrder: (rows: T[]) => T[],
) {
  const rows = useRows(table) as unknown as T[] | undefined;
  const load = useMemo<LocalLoad<T>>(
    () => (rows === undefined ? { status: 'loading' } : { status: 'ready', value: inOrder(rows) }),
    [rows, inOrder],
  );
  const save = useCallback(
    (id: string, fields: Partial<Omit<T, 'id'>>) => upsertRow(table, id, fields),
    [table],
  );
  const remove = useCallback((id: string) => deleteRow(table, id), [table]);
  return { load, save, remove };
}

/**
 * Creates the row or changes the given fields of it, locally and in the Outbox. For a new row pass
 * every required field; for an existing one the fields to set: only those that differ from the
 * local row are sent (Last write wins per field, so a change from the other Member that a pull
 * brought stays). Nothing differs → nothing is written. `local` fields go only into the local row,
 * until the server's copy replaces it: they are never sent (e.g. when an Item was ticked off here,
 * which the server records itself). `records`: what the server will record with it in a row of
 * another table (`Operation.records`).
 */
export async function upsertRow(
  table: SyncedTable,
  id: string,
  fields: Record<string, unknown>,
  local?: Record<string, unknown>,
  records?: Operation['records'],
): Promise<void> {
  await write(
    table,
    id,
    (existing) => {
      const operation = upsertOperation({ table, id, fields, local }, existing);
      return operation && records ? { ...operation, records } : operation;
    },
    records?.table,
  );
}

/** The upsert that sets `fields` on the local row: only those that differ (`undefined`: none). */
function upsertOperation(
  { table, id, fields, local, always }: RowWrite,
  existing: Row | undefined,
): Operation | undefined {
  const different =
    existing === undefined
      ? fields
      : Object.fromEntries(
          Object.entries(fields).filter(([field, value]) => existing[field] !== value),
        );
  const changed = { ...different, ...always };
  if (Object.keys(changed).length === 0) return undefined;
  return { table, id, op: 'upsert', fields: changed, ...(local !== undefined && { local }) };
}

/** One `upsertRow` of an `upsertRows` batch, its `local` fields as there. */
export interface RowWrite {
  table: SyncedTable;
  id: string;
  fields: Record<string, unknown>;
  local?: Record<string, unknown> | undefined;
  /**
   * Fields sent even when the local row has the value already: for what this device may be wrong
   * about, since it says that something happened (a name was asked for) rather than how the row is.
   */
  always?: Record<string, unknown>;
}

/** One `deleteRow` of a `writeRows` batch. */
export interface RowDelete {
  table: SyncedTable;
  id: string;
  delete: true;
  /** What the server asks to know about the delete; sent, never written to a row. */
  fields?: Record<string, unknown>;
}

/**
 * Takes a row off this device only, in a `writeRows` batch: nothing is sent, because the server does
 * the same, or decides otherwise and sends the row again, on the batch's other writes. Nothing goes
 * with it, and a pull that has the row brings it back.
 */
export interface RowForget {
  table: SyncedTable;
  id: string;
  hereOnly: true;
}

/**
 * Several `upsertRow`s in one transaction: their Outbox operations are written together, in this
 * order, or not at all, so the push sends them together (e.g. a new Illness, then its first event;
 * a new Goal, then its Goal list).
 */
export async function upsertRows(writes: readonly RowWrite[]): Promise<void> {
  await writeRows(writes);
}

/**
 * `upsertRows` with deletes among the writes (`deleteRow`s), in this order: e.g. a Habit's delete,
 * then the unit of each Goal the server turns into a Number Goal with it; and `RowForget`s.
 */
export async function writeRows(
  writes: readonly (RowWrite | RowDelete | RowForget)[],
): Promise<void> {
  dismissSaveRejection();
  const tables = [...new Set(writes.map(({ table }) => table))].map((table) =>
    localStore.rows(table),
  );
  const written = await localStore.transaction('rw', [...tables, localStore.outbox], async () => {
    let any = false;
    for (const row of writes) {
      const { table, id } = row;
      if ('hereOnly' in row) {
        await localStore.rows(table).delete(id);
        continue;
      }
      any =
        (await writeIn(table, id, (existing) =>
          'delete' in row
            ? { table, id, op: 'delete', ...(row.fields !== undefined && { fields: row.fields }) }
            : upsertOperation(row, existing),
        )) || any;
    }
    return any;
  });
  if (written) requestSync();
}

/**
 * Deletes the row, locally and in the Outbox. `madeEarlier`: the Member asked for it a while ago
 * (`deferredDelete.ts`), so «Не удалось сохранить» about another change stays, and nothing is
 * written for a row that has gone meanwhile (deleted on another device or in another tab).
 * `records`: what the server will record with it in another row (`Operation.records`).
 */
export async function deleteRow(
  table: SyncedTable,
  id: string,
  { madeEarlier = false, records }: { madeEarlier?: boolean; records?: Operation['records'] } = {},
): Promise<void> {
  await write(
    table,
    id,
    (existing) =>
      madeEarlier && existing === undefined
        ? undefined
        : { table, id, op: 'delete', ...(records !== undefined && { records }) },
    records?.table,
    { madeEarlier },
  );
}

/**
 * Marks something for the Member (a Pin, a Mute): a row of `table` with `fields` while it is on.
 * `marks` are the rows it has now: marking adds one unless there is one, unmarking deletes them all
 * (two devices marking offline make two).
 */
export async function setMarked(
  table: SyncedTable,
  marks: readonly { id: string }[],
  fields: Record<string, unknown>,
  value: boolean,
): Promise<void> {
  if (!value) for (const { id } of marks) await deleteRow(table, id);
  else if (marks.length === 0) await upsertRow(table, crypto.randomUUID(), fields);
}

/**
 * Writes the operation `operationFor` makes from the local row (`undefined`: nothing to write) to
 * the local row and the Outbox, in one transaction, then asks the engine to sync.
 */
async function write(
  table: SyncedTable,
  id: string,
  operationFor: (existing: Row | undefined) => Operation | undefined,
  recordsTable: SyncedTable = table,
  { madeEarlier = false }: { madeEarlier?: boolean } = {},
) {
  // The Member is making the next change: «Не удалось сохранить» about an earlier one goes.
  if (!madeEarlier) dismissSaveRejection();
  const written = await localStore.transaction(
    'rw',
    [localStore.rows(table), localStore.rows(recordsTable), localStore.outbox],
    () => writeIn(table, id, operationFor),
  );
  if (written) requestSync();
}

/** The body of `write`, inside a transaction over the row's table and the Outbox. */
async function writeIn(
  table: SyncedTable,
  id: string,
  operationFor: (existing: Row | undefined) => Operation | undefined,
): Promise<boolean> {
  const existing = await localStore.rows(table).get(id);
  const operation = operationFor(existing);
  if (operation === undefined) return false;
  await applyLocally(operation);
  if (operation.records !== undefined) await applyRecords(operation.id, operation.records);
  // An upsert with no local row creates it (`Operation.creates`).
  const creates = operation.op === 'upsert' && existing === undefined;
  await localStore.outbox.add(creates ? { ...operation, creates } : operation);
  return true;
}
