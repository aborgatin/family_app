import Dexie, { type Table } from 'dexie';
import { clearKeptFiles } from '@/shared/files';

/*
 * The local store (ADR-0003, spec #3 "Client"): an IndexedDB database (Dexie) with one table per
 * syncable server table, the Outbox and the stored Version. Only the sync engine and the hooks in
 * this folder touch it; features go through `@/shared/sync`.
 *
 * Adding a syncable table: add its name to `SYNCED_TABLES` and a new `this.version(n).stores()`
 * below that declares it (keep every older version as it is). Dexie upgrades keep every table not
 * declared `null`, so the Outbox and unsent changes survive the upgrade. The first pull after the
 * update is a full one (`storedVersionCoversEveryTable`), for the new table's rows the older app
 * skipped.
 */

/** The syncable tables the client keeps, named as the server's sync API names them. */
export const SYNCED_TABLES = [
  'member',
  'child',
  'child_field',
  'child_field_value',
  'list',
  'item',
  'category',
  'item_history',
  'mute',
  'illness',
  'illness_event',
  'medicine',
  'document',
  'goals_profile',
  'life_area',
  'area_rating',
  'goal',
  'habit',
  'check_in',
  'monthly_review',
  'idea',
  'idea_comment',
  'pin',
  'module_choice',
  'recipe',
  'usually_at_home',
  'item_recipe',
  'folder',
  'link',
  'folder_pin',
  'last_folder',
  'folder_mute',
  'course',
  'course_schedule',
  'course_payment',
  'lesson_change',
  'course_break',
  'kept_page',
] as const;
export type SyncedTable = (typeof SYNCED_TABLES)[number];

export function isSyncedTable(name: string): name is SyncedTable {
  return (SYNCED_TABLES as readonly string[]).includes(name);
}

/**
 * A row of a syncable table: its id and the fields the server sends for it, plus the Version the
 * pull sent it with (`version`; absent on a row this device created and no pull has brought yet).
 */
export interface Row {
  id: string;
  [field: string]: unknown;
}

/** One Outbox operation, as the push sends it. `seq` orders the Outbox. */
export interface Operation {
  seq?: number;
  table: SyncedTable;
  id: string;
  op: 'upsert' | 'delete';
  /**
   * An upsert carries only the fields that changed (all of them when it creates the row); a delete
   * only what the server asks to know about it (`RowDelete.fields`).
   */
  fields?: Record<string, unknown>;
  /**
   * Fields written to the local row with the upsert but never sent: what the device knows only
   * until the server's copy arrives (e.g. when an Item was ticked off here). Kept with the
   * operation, so a pull while it is pending applies them again.
   */
  local?: Record<string, unknown>;
  /**
   * What the server will record by itself with this operation, in the row `id` of `table`, if it is
   * here, or without an `id` in the Member's one row of it (`ONE_ROW_TABLES`): written to that local
   * row with the operation, never sent, and again after a pull while the operation is pending. It
   * outlives the operation's own row.
   */
  records?: { table: SyncedTable; id?: string; fields: Record<string, unknown> };
  /**
   * Set on an upsert written when the device had no row with this id: it creates the row. A full
   * pull, which leaves deleted rows out, re-applies pending upserts of a row it didn't send only
   * when one of them creates it (an unsent new row), never onto a row the server deleted or hid.
   */
  creates?: true;
}

/**
 * Rows of one table that belong to a row of another (`key` holds the parent's id): when the
 * parent goes (a tombstone, or the server ignoring a change to it because it is deleted), its
 * local rows go with it. Declared with the tables, so the engine needs no table's name.
 */
export const DEPENDENT_TABLES: readonly { parent: SyncedTable; table: SyncedTable; key: string }[] =
  [
    { parent: 'child', table: 'list', key: 'childId' },
    { parent: 'child', table: 'child_field_value', key: 'childId' },
    { parent: 'child_field', table: 'child_field_value', key: 'childFieldId' },
    { parent: 'list', table: 'item', key: 'listId' },
    { parent: 'item', table: 'item_recipe', key: 'itemId' },
    { parent: 'list', table: 'category', key: 'listId' },
    { parent: 'list', table: 'item_history', key: 'listId' },
    { parent: 'list', table: 'mute', key: 'listId' },
    { parent: 'child', table: 'illness', key: 'childId' },
    { parent: 'illness', table: 'illness_event', key: 'illnessId' },
    { parent: 'child', table: 'document', key: 'childId' },
    { parent: 'illness_event', table: 'document', key: 'illnessEventId' },
    { parent: 'life_area', table: 'area_rating', key: 'lifeAreaId' },
    { parent: 'goal', table: 'list', key: 'goalId' },
    { parent: 'habit', table: 'check_in', key: 'habitId' },
    { parent: 'idea', table: 'idea_comment', key: 'ideaId' },
    { parent: 'folder', table: 'link', key: 'folderId' },
    { parent: 'folder', table: 'folder_mute', key: 'folderId' },
    { parent: 'link', table: 'kept_page', key: 'linkId' },
    { parent: 'child', table: 'course', key: 'childId' },
    { parent: 'course', table: 'course_schedule', key: 'courseId' },
    { parent: 'course', table: 'course_payment', key: 'courseId' },
    { parent: 'course', table: 'lesson_change', key: 'courseId' },
    { parent: 'course', table: 'course_break', key: 'courseId' },
  ];

/**
 * Tables whose rows stay when deleted, marked `deleted: true`, because other rows still show them:
 * a deleted Medicine keeps its name on past doses. The server pulls such a row with its fields and
 * `deleted`, never as a tombstone; deleting it here, or the server ignoring a change to it, marks
 * the local row the same way until the pull brings the server's copy.
 */
const KEPT_WHEN_DELETED: readonly SyncedTable[] = ['medicine'];

/**
 * Tables with one row per Member, its id the server's: a row this device made up before the first
 * one arrived gives way to it.
 */
export const ONE_ROW_TABLES: readonly SyncedTable[] = ['last_folder'];

/**
 * The store's schema, one entry per Dexie version (the first is version 1), each with the tables
 * it adds or re-indexes. A new table or index is a new entry at the end; an entry never changes,
 * so a device's older store upgrades on open. The store-upgrade tests build an older store from
 * the first entries (`upgradeStoreFrom` in `@/test/olderStore`).
 */
export const STORE_SCHEMA: readonly Readonly<Record<string, string>>[] = [
  { member: 'id', child: 'id', outbox: '++seq', meta: 'key' },
  { child_field: 'id', list: 'id' },
  // Items are indexed by their List: a tombstoned List takes its local Items with it.
  { item: 'id, listId' },
  // Categories of a Shopping list, indexed by their List like Items (a dependent table).
  { category: 'id, listId' },
  // A Shopping list's Item history (names for autocomplete), a dependent table of the List too.
  { item_history: 'id, listId' },
  // Child lists: a List may belong to a Child, so Lists are indexed by it (a dependent table).
  { list: 'id, childId' },
  // Child field values (a timeline of entries), dependent on their Child and their Child field.
  { child_field_value: 'id, childId, childFieldId' },
  // The Member's own Mutes (spec #104), dependent on their List.
  { mute: 'id, listId' },
  // Medical cards (spec #128): Illnesses, dependent on their Child (none for a Member's card);
  // their Illness events, dependent on their Illness; the Family's Medicines, which Medicine doses
  // name; Documents, dependent on their Child and on their Illness event.
  {
    illness: 'id, childId',
    illness_event: 'id, illnessId',
    medicine: 'id',
    document: 'id, childId, illnessEventId',
  },
  // «Цели и сферы» (spec #151): the Member's Goals switch, their own row only.
  { goals_profile: 'id' },
  // The Member's Life areas (#155).
  { life_area: 'id' },
  // The Member's Area ratings (#156), dependent on their Life area.
  { area_rating: 'id, lifeAreaId' },
  // The Member's Goals (#157). Not dependent on their Life area: deleting it leaves them in «Без
  // сферы» (the server clears their `lifeAreaId`; until its copy arrives they show there anyway).
  { goal: 'id' },
  // Goal lists (#158): a List may hold a Goal's steps, so Lists are indexed by it too (a dependent
  // table of the Goal).
  { list: 'id, childId, goalId' },
  // The Member's Habits (#160), not dependent on their Life area (as Goals), and their Check-ins,
  // dependent on their Habit.
  { habit: 'id', check_in: 'id, habitId' },
  // The Member's Monthly reviews (#162), one per month, its id from the Member and the month.
  { monthly_review: 'id' },
  // Ideas «Идеи» (spec #189, #191): every Member's suggestions for the app.
  { idea: 'id' },
  // An Idea's Discussion (#192): its comments, dependent on their Idea.
  { idea_comment: 'id, ideaId' },
  // The Member's own Pins (spec #13, #214), indexed by their List but not a dependent table of it:
  // a List the other Member makes Private leaves as a tombstone while its Pin stays, to show again
  // once it is Shared again (the server deletes the Pins of a deleted List itself).
  { pin: 'id, listId' },
  // The Member's own Module choices (#234) and Home block choices (#237), one per Module or block,
  // its id from the Member and the Module's or block's code.
  { module_choice: 'id' },
  // The Family's Recipes (spec #218, #252), their Ingredients and steps inside.
  { recipe: 'id' },
  // Which Ingredient names the Family usually has at home (#255), one per name, its id the name's.
  { usually_at_home: 'id' },
  // Which Recipes a Shopping list's Items were added for (#256), a dependent table of the Item.
  { item_recipe: 'id, itemId' },
  // «Ссылки» (spec #235, #262): Folders; the Links in them, a dependent table; the Member's own
  // Pins of Folders, not dependent, as Lists' Pins; the Folder the Member used last, one row.
  {
    folder: 'id',
    link: 'id, folderId',
    folder_pin: 'id, folderId',
    last_folder: 'id',
  },
  // The Member's own Mutes of Folders (#264), dependent on their Folder, as Lists' Mutes.
  { folder_mute: 'id, folderId' },
  // «Занятия» (spec #330, #332): Courses, dependent on their Child (none for a Member's own), and
  // the versions of their schedule, dependent on their Course, one per day, its id from both.
  { course: 'id, childId', course_schedule: 'id, courseId' },
  // The Payments of Courses (#334), dependent on their Course.
  { course_payment: 'id, courseId' },
  // Their cancelled, moved and added Lessons (#335), dependent on their Course too.
  { lesson_change: 'id, courseId' },
  // Their Breaks (#337), dependent on their Course too.
  { course_break: 'id, courseId' },
  // The Links' Kept pages (#308), dependent on their Link.
  { kept_page: 'id, linkId' },
];

interface Meta {
  key: string;
  value: unknown;
}

class LocalStore extends Dexie {
  declare outbox: Table<Operation, number>;
  declare meta: Table<Meta, string>;

  constructor() {
    super('family-app');
    STORE_SCHEMA.forEach((stores, index) => this.version(index + 1).stores(stores));
  }

  rows(table: SyncedTable): Table<Row, string> {
    return this.table(table);
  }

  syncedTables(): Table<Row, string>[] {
    return SYNCED_TABLES.map((table) => this.rows(table));
  }
}

export const localStore = new LocalStore();

const VERSION_KEY = 'version';

/** The high-water Version of the last pull; 0 before the first. */
export async function storedVersion(): Promise<number> {
  const meta = await localStore.meta.get(VERSION_KEY);
  return typeof meta?.value === 'number' ? meta.value : 0;
}

/**
 * Stores the high-water Version with the tables it covers: an app version that doesn't know a table
 * skips its rows in a pull, yet stores the Version past them.
 */
export async function storeVersion(version: number): Promise<void> {
  await localStore.meta.bulkPut([
    { key: VERSION_KEY, value: version },
    { key: TABLES_KEY, value: [...SYNCED_TABLES] },
  ]);
}

const TABLES_KEY = 'tables';

/**
 * Whether the stored Version covers every table this app version keeps. When an update adds a
 * table, it doesn't (nor in a store from before the tables were recorded): only a full pull brings
 * the rows the older app skipped.
 */
export async function storedVersionCoversEveryTable(): Promise<boolean> {
  const covered = await coveredTables();
  return SYNCED_TABLES.every((table) => covered.includes(table));
}

/** Whether a pull has brought `table`'s rows: not on a new device, nor just after an update adds it. */
export async function storedVersionCovers(table: SyncedTable): Promise<boolean> {
  return (await coveredTables()).includes(table);
}

/** The tables the stored Version covers (`storeVersion`). */
async function coveredTables(): Promise<unknown[]> {
  const meta = await localStore.meta.get(TABLES_KEY);
  return Array.isArray(meta?.value) ? (meta.value as unknown[]) : [];
}

/** The Member whose data the store holds (set when they log in on this device). */
const OWNER_KEY = 'owner';

/**
 * Empties every table of the store, whatever tables it has: rows, the Outbox and the meta (stored
 * Version, owner). Logging out leaves nothing of the Member's data on the device.
 */
export async function wipeLocalStore(): Promise<void> {
  await localStore.transaction('rw', localStore.tables, () =>
    Promise.all(localStore.tables.map((table) => table.clear())),
  );
}

/**
 * Makes the store `memberId`'s before sync starts: kept when it already is theirs (a session that
 * ended keeps unsent changes for the same Member) or nobody's yet, wiped first when it holds
 * another Member's data, so their Outbox is never sent under this session. The files kept on the
 * device go first: were the app closed in between, the store would still be the other Member's.
 */
export async function claimLocalStore(memberId: string): Promise<void> {
  const before = (await localStore.meta.get(OWNER_KEY))?.value;
  if (before !== undefined && before !== memberId) await clearKeptFiles();
  await localStore.transaction('rw', localStore.tables, async () => {
    const owner = (await localStore.meta.get(OWNER_KEY))?.value;
    if (owner === memberId) return;
    if (owner !== undefined) {
      await Promise.all(localStore.tables.map((table) => table.clear()));
    }
    await localStore.meta.put({ key: OWNER_KEY, value: memberId });
  });
}

/** A copy of the owner as the app last knew them online (the session's Member). */
const OWNER_COPY_KEY = 'ownerCopy';

/**
 * Keeps a copy of the store's owner on the device, so the app can start as them with no
 * connection (`ownerCopy`). Ignored unless `owner` is the store's owner; wiped with the store.
 */
export async function saveOwnerCopy(owner: { id: string }): Promise<void> {
  await localStore.transaction('rw', localStore.meta, async () => {
    if ((await localStore.meta.get(OWNER_KEY))?.value !== owner.id) return;
    await localStore.meta.put({ key: OWNER_COPY_KEY, value: owner });
  });
}

/** The copy `saveOwnerCopy` kept of the store's owner; `undefined` when the store has none. */
export async function ownerCopy(): Promise<unknown> {
  return localStore.transaction('r', localStore.meta, async () => {
    const owner = (await localStore.meta.get(OWNER_KEY))?.value;
    const copy = (await localStore.meta.get(OWNER_COPY_KEY))?.value;
    return owner !== undefined && (copy as { id?: unknown } | undefined)?.id === owner
      ? copy
      : undefined;
  });
}

/**
 * Removes local rows of `table` that are gone on the server, and the rows that depend on them
 * (`DEPENDENT_TABLES`); rows of a `KEPT_WHEN_DELETED` table stay, marked `deleted: true`. Needs a
 * surrounding transaction over the synced tables.
 */
export async function removeLocally(table: SyncedTable, ids: readonly string[]): Promise<void> {
  if (ids.length === 0) return;
  if (KEPT_WHEN_DELETED.includes(table)) {
    for (const id of ids) await localStore.rows(table).update(id, { deleted: true });
    return;
  }
  await localStore.rows(table).bulkDelete([...ids]);
  for (const dependent of DEPENDENT_TABLES.filter(({ parent }) => parent === table)) {
    const rows = await localStore.rows(dependent.table).where(dependent.key).anyOf(ids).toArray();
    await removeLocally(
      dependent.table,
      rows.map(({ id }) => id),
    );
  }
}

/** Applies an operation to the local rows (not the Outbox): what the server will do with it. */
export async function applyLocally(operation: Operation): Promise<void> {
  const rows = localStore.rows(operation.table);
  if (operation.op === 'delete') {
    // A `KEPT_WHEN_DELETED` row stays, marked deleted (as `removeLocally` does).
    if (KEPT_WHEN_DELETED.includes(operation.table))
      await rows.update(operation.id, { deleted: true });
    else await rows.delete(operation.id);
    return;
  }
  const existing = await rows.get(operation.id);
  await rows.put({ ...existing, ...operation.fields, ...operation.local, id: operation.id });
}

/**
 * Writes what the server will record with the operation (`Operation.records`); `id` is the
 * Member's one row's until the server's arrives. Call it only with something to write: awaiting
 * nothing ends a Dexie transaction.
 */
export async function applyRecords(
  id: string,
  records: NonNullable<Operation['records']>,
): Promise<void> {
  const rows = localStore.rows(records.table);
  if (records.id !== undefined) {
    await rows.update(records.id, records.fields);
    return;
  }
  const existing = await rows.toCollection().first();
  await rows.put({ id, ...existing, ...records.fields });
}
