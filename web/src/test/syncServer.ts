import { http, HttpResponse } from 'msw';
import { dayOf, dayParts } from '@/shared/dates';
import { medicineKey } from '@/features/medical/useMedicines';
import { anna } from './fixtures';
import { liveUpdates } from './eventSource';
import { network } from './network';
import { NAME_ONLY } from './recipes';

/*
 * A fake of the server's sync API (`POST /api/sync/push`, `GET /api/sync/pull`) for MSW, installed
 * for every test by `server.ts` and emptied after each. It behaves like the real one where the
 * client can tell: a global Version, per-field Last write wins by arrival, delete wins (but an Area
 * rating rated again after «—» comes back, #156), tombstones
 * after a first sync, and the table rules a screen relies on: a deleted row takes the rows that
 * belong to it (`CASCADES`: a Child its Child lists, Child field values, Illnesses and Documents, a List its Items,
 * Categories and Item history, a Goal its Goal list), and a Child field value is a timeline entry (stamped with `recordedAt`, never
 * changed, ignored for a deleted Child or Child field), a List made Private loses the Assignee
 * of every one of its Items, and a repeating Item turned Done (pushed, or by `change`) hands its
 * Repeat on to its next occurrence, a new open Item (ADR-0009); a pushed `done` change stamps
 * `doneAt` with the server's clock (`now()`), and a List upsert carrying `hideDone` (a press's id)
 * stamps the List's `doneHiddenAt` once per press (only on a Todo list:
 * `list.hide_done_not_todo`; ticket #93), the press not stored itself, and a Medicine's name is
 * unique ignoring case (`medicine.duplicate`, or kept deleted when new) and a deleted one stays a row marked `deleted`; a seeded row is stored as it is. Tests seed rows, read what was pushed, and switch it offline or make it
 * reject operations. An Item's links to Recipes follow `lists.ItemRecipeService` (#256): the delete of
 * an open Item's last link takes it back unless it is `typed`, and what shows it is there for another
 * reason brings it back; a link to a deleted Recipe is no reason.
 *
 *   syncServer.seed('child', [masha, petya]);   // rows the next pull returns
 *   syncServer.goOffline();                      // the network is gone (`network.goOffline()`)
 *   syncServer.rejectWhen((op) => op.id === masha.id);
 *   syncServer.operations('child')               // every operation pushed, in order
 *   syncServer.row('child', masha.id)            // the server's copy now
 *   const release = syncServer.holdPulls();      // pulls wait until release()
 */

export interface PushedOperation {
  table: string;
  id: string;
  op: 'upsert' | 'delete';
  fields?: Record<string, unknown>;
}

export interface Push {
  operations: PushedOperation[];
  /** The `X-XSRF-TOKEN` header the push carried. */
  csrf: string | null;
}

interface StoredRow {
  table: string;
  id: string;
  version: number;
  deleted: boolean;
  fields: Record<string, unknown>;
}

type Rejecter = (
  operation: PushedOperation,
) => { code: string; params?: Record<string, unknown> } | boolean;

/**
 * What the server soft-deletes together with a row, in the same operation: the rows of `table`
 * whose `key` field holds the deleted `parent` row's id, and so on down. A deleted Child takes its
 * Child lists, whoever owns them, and its Child field values; a deleted Child field takes its
 * Child field values (spec #81); a deleted List takes its Items, Categories, Item history and
 * Pins (`ListService.deleteWithContent`, #214), and its Mutes (`lists.ListUnshared`, #111); a
 * deleted Child
 * takes their Illnesses, and a deleted Illness its events (`medical.IllnessService`, #129); a
 * deleted Child takes their Documents, and a deleted event its Document (`medical.DocumentService`,
 * #133, #134); a deleted Life area takes its Area ratings (`goals.LifeAreaService`, #156); a
 * deleted Goal takes its Goal list (`lists.GoalDeleted`, #158), and with it the list's Items; a
 * deleted Habit takes its Check-ins (`goals.HabitService`, #160), after turning the Goals counting
 * it into Number Goals (`countManually`, #161); a deleted Idea takes its comments
 * (`ideas.IdeaService`, #192); a deleted Folder takes its Links and Pins (`links.FolderService`,
 * #262), and its Mutes (`links.FolderUnshared`, #264); a deleted Link takes its Kept page
 * (`links.KeptPages`, #308); a deleted Child takes their Courses, and a deleted Course its schedule
 * (`lessons.CourseService`, #332), its Payments (#334), the changes to its Lessons (#335) and its
 * Breaks (#337).
 */
const CASCADES: readonly { parent: string; table: string; key: string }[] = [
  { parent: 'child', table: 'list', key: 'childId' },
  { parent: 'child', table: 'child_field_value', key: 'childId' },
  { parent: 'child_field', table: 'child_field_value', key: 'childFieldId' },
  { parent: 'list', table: 'item', key: 'listId' },
  { parent: 'item', table: 'item_recipe', key: 'itemId' },
  { parent: 'list', table: 'category', key: 'listId' },
  { parent: 'list', table: 'item_history', key: 'listId' },
  { parent: 'list', table: 'mute', key: 'listId' },
  { parent: 'list', table: 'pin', key: 'listId' },
  { parent: 'child', table: 'illness', key: 'childId' },
  { parent: 'illness', table: 'illness_event', key: 'illnessId' },
  { parent: 'child', table: 'document', key: 'childId' },
  { parent: 'illness_event', table: 'document', key: 'illnessEventId' },
  { parent: 'life_area', table: 'area_rating', key: 'lifeAreaId' },
  { parent: 'goal', table: 'list', key: 'goalId' },
  { parent: 'habit', table: 'check_in', key: 'habitId' },
  { parent: 'idea', table: 'idea_comment', key: 'ideaId' },
  { parent: 'folder', table: 'link', key: 'folderId' },
  { parent: 'link', table: 'kept_page', key: 'linkId' },
  { parent: 'folder', table: 'folder_pin', key: 'folderId' },
  { parent: 'folder', table: 'folder_mute', key: 'folderId' },
  { parent: 'child', table: 'course', key: 'childId' },
  { parent: 'course', table: 'course_schedule', key: 'courseId' },
  { parent: 'course', table: 'course_payment', key: 'courseId' },
  { parent: 'course', table: 'lesson_change', key: 'courseId' },
  { parent: 'course', table: 'course_break', key: 'courseId' },
];

/**
 * Rows that only point at a row of another table (`key` holds its id): when it is deleted, the key
 * is cleared and the row stays. A deleted Life area leaves its Goals and Habits in «Без сферы»
 * (`goals.GoalService`, #157; `goals.HabitService`, #160).
 */
const DETACHES: readonly { parent: string; table: string; key: string }[] = [
  { parent: 'life_area', table: 'goal', key: 'lifeAreaId' },
  { parent: 'life_area', table: 'habit', key: 'lifeAreaId' },
];

/**
 * Rows whose id is derived from what they record (UUID v5): deleted, an upsert of the same id
 * restores them while the row `key` points at is there. Of `lesson_change` only a scheduled
 * Lesson's: an added one has a random id and stays deleted (`lessons.LessonChangeService`, #335).
 */
const RESTORED_WITH: readonly { parent: string; table: string; key: string }[] = [
  { parent: 'life_area', table: 'area_rating', key: 'lifeAreaId' },
  { parent: 'habit', table: 'check_in', key: 'habitId' },
  { parent: 'idea', table: 'idea_comment', key: 'ideaId' },
  { parent: 'course', table: 'course_schedule', key: 'courseId' },
  { parent: 'course', table: 'lesson_change', key: 'courseId' },
];

/**
 * The id the server gives the Member's `last_folder` row with their first Link: above any id a
 * device makes up, so a made-up row left beside it is always read first and shows in a test.
 */
const FIRST_LAST_FOLDER_ID = 'ffffffff-ffff-4fff-bfff-ffffffffffff';

/** The rejection used when `rejectWhen`'s predicate just answers `true`. */
const VALIDATION_FAILED = { code: 'validation.failed', params: { errors: [] } };

class FakeSyncServer {
  private version = 0;
  /** The last moment `now()` gave (ms). */
  private lastStamp = 0;
  /** Per List, the id of the press of «Скрыть» that set its `doneHiddenAt` (never pulled). */
  private hidePresses = new Map<string, string>();
  private stored = new Map<string, StoredRow>();
  /** The ids of the Items deleted by × on their last Recipe's chip, not by a Member (#256). */
  private takenBack = new Set<string>();
  /** Only push and pull fail (`failSyncOnly()`); a lost network is `network.goOffline()`. */
  private syncFailing = false;
  private rejecter: Rejecter | undefined;
  private heldPull: Promise<void> | undefined;
  /** Every push received, in order (failed ones while offline are not received). */
  readonly pushes: Push[] = [];
  /** The `since` of every pull received. */
  readonly pulls: number[] = [];

  readonly handlers = [
    http.post('/api/sync/push', async ({ request }) => {
      if (this.syncFailing) return HttpResponse.error();
      const body = (await request.json()) as { operations: PushedOperation[] };
      this.pushes.push({
        operations: body.operations,
        csrf: request.headers.get('X-XSRF-TOKEN'),
      });
      const results = body.operations.map((operation) => this.apply(operation));
      return HttpResponse.json({ results, version: this.version });
    }),
    http.get('/api/sync/pull', async ({ request }) => {
      if (this.syncFailing) return HttpResponse.error();
      const since = Number(new URL(request.url).searchParams.get('since'));
      this.pulls.push(since);
      // A held pull answers with the server's state at release time.
      await this.heldPull;
      const changes = [...this.stored.values()]
        .filter((row) => row.version > since && (since > 0 || !row.deleted))
        .sort((a, b) => a.version - b.version)
        .map(({ table, id, version, deleted, fields }) =>
          deleted ? { table, id, version, deleted } : { table, id, version, deleted, fields },
        );
      return HttpResponse.json({ changes, version: this.version });
    }),
  ];

  /** Back to an empty server, online, rejecting nothing. */
  reset() {
    this.version = 0;
    this.lastStamp = 0;
    this.hidePresses.clear();
    this.stored.clear();
    this.takenBack.clear();
    this.syncFailing = false;
    this.rejecter = undefined;
    this.heldPull = undefined;
    this.pushes.length = 0;
    this.pulls.length = 0;
  }

  /** Stores rows (`{id, ...fields}`) as if another device had written them, each a new Version. */
  seed(table: string, rows: readonly ({ id: string } & Record<string, unknown>)[]) {
    if (rows.length === 0) {
      throw new Error(
        `syncServer.seed('${table}', []) changes nothing; to remove a row use change(table, id, 'deleted')`,
      );
    }
    for (const { id, ...fields } of rows) {
      this.put(table, id, fields, false);
    }
  }

  /**
   * Changes or deletes a row as if the other Member had done it (the next pull returns it).
   * `'hidden'` sends it as a tombstone and nothing goes with it, as a List does when the other
   * Member makes it Private (A1): the rows pointing at it (a Pin) stay on the server; a later
   * `change` brings it back, as making it Shared again does.
   */
  change(table: string, id: string, fields: Record<string, unknown> | 'deleted' | 'hidden') {
    const current = this.stored.get(key(table, id));
    if (current === undefined) {
      throw new Error(`syncServer.change: no ${table} ${id} on the server; seed it first`);
    }
    if (fields === 'deleted') {
      this.delete(table, id);
    } else if (fields === 'hidden') {
      this.put(table, id, current.fields, true);
    } else {
      this.write(table, id, { ...current.fields, ...fields }, false);
    }
  }

  /** The last Version handed out: what a live-update `changed` event carries. */
  get latestVersion(): number {
    return this.version;
  }

  /** The server's copy of a row (`{id, ...fields}`), or `undefined` if absent or deleted. */
  row(table: string, id: string): Record<string, unknown> | undefined {
    const row = this.stored.get(key(table, id));
    return row === undefined || row.deleted ? undefined : { id, ...row.fields };
  }

  /** The server's copies of the rows of `table` that aren't deleted (`{id, ...fields}`). */
  rows(table: string): ({ id: string } & Record<string, unknown>)[] {
    return [...this.stored.values()]
      .filter((row) => row.table === table && !row.deleted)
      .map((row) => ({ id: row.id, ...row.fields }));
  }

  /** Every operation pushed for `table`, in arrival order. */
  operations(table: string): PushedOperation[] {
    return this.pushes.flatMap((push) => push.operations.filter((op) => op.table === table));
  }

  /** The whole network goes (`network.goOffline()`): every request fails, the sync API with it. */
  goOffline() {
    network.goOffline();
  }

  /** The network is back and the sync API answers again. */
  goOnline() {
    network.goOnline();
    this.syncFailing = false;
  }

  /**
   * Only push and pull fail (MSW network error) while every other request still answers. Use it
   * only when a test is about that split; a lost connection is `goOffline()`.
   */
  failSyncOnly() {
    this.syncFailing = true;
  }

  /**
   * Makes pulls wait until `release()` (then they answer with the server's state at that time), to
   * change things while a pull is in flight.
   */
  holdPulls(): () => void {
    let release = () => {
      // Replaced below, once the promise exists.
    };
    this.heldPull = new Promise((resolve) => {
      release = () => {
        this.heldPull = undefined;
        resolve();
      };
    });
    return release;
  }

  /**
   * Rejects the operations `rejecter` picks: `true` rejects as `validation.failed`, an object
   * gives the `{code, params}`.
   */
  rejectWhen(rejecter: Rejecter) {
    this.rejecter = rejecter;
  }

  private apply(operation: PushedOperation) {
    const rejection = this.rejecter?.(operation);
    if (rejection !== undefined && rejection !== false) {
      const { code, params = {} } = rejection === true ? VALIDATION_FAILED : rejection;
      return { status: 'rejected', code, params };
    }
    if (operation.table === 'item') {
      const item = this.itemOperation(operation);
      if (item === undefined) return { status: 'ignored' };
      operation = item;
    }
    const current = this.stored.get(key(operation.table, operation.id));
    if (operation.table === 'item_recipe') return this.applyToItemRecipe(operation, current);
    if (operation.table === 'medicine') return this.applyToMedicine(operation, current);
    // An Area rating taken back comes back when rated again, unless its Life area is gone (#156);
    // a Check-in unchecked, when checked in again, unless its Habit is gone (#160).
    const parent = RESTORED_WITH.find(({ table }) => table === operation.table);
    const restored =
      parent !== undefined &&
      operation.op === 'upsert' &&
      current !== undefined &&
      !this.gone(parent.parent, current.fields[parent.key]) &&
      !(operation.table === 'lesson_change' && current.fields.scheduledDay === null);
    if (
      (current?.deleted === true && !restored) ||
      (operation.op === 'delete' && current === undefined)
    ) {
      return { status: 'ignored' };
    }
    if (operation.op === 'delete') {
      this.delete(operation.table, operation.id);
    } else if (operation.table === 'list' && operation.fields?.hideDone !== undefined) {
      // Hide done (ticket #93): the id of a press, not a stored field; the server stamps its own
      // time, once per press (the press that set the moment, pushed again, changes nothing).
      const { hideDone, ...fields } = operation.fields;
      const merged = { ...current?.fields, ...fields };
      if (typeof hideDone !== 'string') return { status: 'rejected', ...VALIDATION_FAILED };
      if (merged.kind !== 'TODO') {
        return {
          status: 'rejected',
          code: 'list.hide_done_not_todo',
          params: { listId: operation.id },
        };
      }
      const stamp =
        this.hidePresses.get(operation.id) === hideDone ? {} : { doneHiddenAt: this.now() };
      this.hidePresses.set(operation.id, hideDone);
      this.write(operation.table, operation.id, { ...merged, ...stamp }, false);
    } else if (operation.table === 'course') {
      // The pull always has both days, `null` for a Course never finished or resumed (#337).
      const unfinished = { finishedDay: null, resumedDay: null };
      this.write(
        operation.table,
        operation.id,
        { ...unfinished, ...current?.fields, ...operation.fields },
        false,
      );
    } else if (operation.table === 'course_schedule') {
      // `changedOn` (#336) only says when the change was made: checked by the server, not stored.
      const fields = { ...current?.fields, ...operation.fields };
      delete fields.changedOn;
      this.write(operation.table, operation.id, fields, false);
    } else if (operation.table === 'item' && operation.fields?.done !== undefined) {
      // Done changed: the server records when (`doneAt`); set to its current value, nothing.
      const { done } = operation.fields;
      const stamp =
        current?.fields.done === done ? {} : { doneAt: done === true ? this.now() : null };
      this.write(
        operation.table,
        operation.id,
        { ...current?.fields, ...operation.fields, ...stamp },
        false,
      );
    } else if (operation.table === 'child_field_value') {
      // A timeline entry (ADR-0007): never changed once recorded, stamped by the server, and not
      // recorded for a deleted Child or Child field.
      if (current !== undefined) return { status: 'applied' };
      const { childId, childFieldId } = operation.fields ?? {};
      if (this.gone('child', childId) || this.gone('child_field', childFieldId)) {
        return { status: 'ignored' };
      }
      this.write(
        operation.table,
        operation.id,
        { ...operation.fields, recordedAt: new Date().toISOString() },
        false,
      );
    } else if (operation.table === 'idea_comment') {
      // A comment (#192): never changed once written, stamped by the server, the Idea's latest
      // activity; one that declines sets the Idea's status after it.
      if (current !== undefined) return { status: 'applied' };
      const ideaId = String(operation.fields?.ideaId);
      const idea = this.stored.get(key('idea', ideaId));
      if (idea === undefined || idea.deleted) return { status: 'ignored' };
      const now = this.now();
      this.write(operation.table, operation.id, { ...operation.fields, createdAt: now }, false);
      const declined = operation.fields?.declines === true ? { status: 'declined' } : {};
      this.write('idea', ideaId, { ...idea.fields, ...declined, lastActivityAt: now }, false);
    } else if (operation.table === 'folder' && current === undefined) {
      // A new Folder (#262): the pushing Member (Anna) owns it.
      this.write(
        operation.table,
        operation.id,
        { ...operation.fields, ownerId: anna.id, starting: false, createdAt: this.now() },
        false,
      );
    } else if (operation.table === 'link' && current === undefined) {
      // A new Link (#262): the pushing Member (Anna) is its Creator, and has used its Folder last;
      // not saved into a deleted Folder.
      const { folderId } = operation.fields ?? {};
      if (this.gone('folder', folderId)) return { status: 'ignored' };
      const now = this.now();
      this.write(
        operation.table,
        operation.id,
        { ...operation.fields, creatorId: anna.id, createdAt: now },
        false,
      );
      const last = this.rows('last_folder')[0]?.id ?? FIRST_LAST_FOLDER_ID;
      this.write('last_folder', last, { folderId }, false);
    } else if (operation.table === 'course_payment' && current === undefined) {
      // A new Payment (#334): the pushing Member (Anna) recorded it.
      this.write(
        operation.table,
        operation.id,
        { ...operation.fields, recordedById: anna.id, via: null },
        false,
      );
    } else if (operation.table === 'recipe' && current === undefined) {
      // A new Recipe (#252): the server stamps when it was made; what it doesn't carry is none.
      this.write(
        operation.table,
        operation.id,
        { ...NAME_ONLY, ...operation.fields, createdAt: this.now() },
        false,
      );
    } else if (operation.table === 'idea' && current === undefined) {
      // A new Idea (#191): the server stamps when it was made, its last activity then too.
      const now = this.now();
      this.write(
        operation.table,
        operation.id,
        { status: 'new', ...operation.fields, createdAt: now, lastActivityAt: now },
        false,
      );
    } else if (
      operation.table === 'idea' &&
      operation.fields?.status !== undefined &&
      operation.fields.status !== current?.fields.status
    ) {
      // A status move (#194) is the Idea's latest activity, stamped by the server.
      this.write(
        operation.table,
        operation.id,
        { ...current?.fields, ...operation.fields, lastActivityAt: this.now() },
        false,
      );
    } else {
      this.write(operation.table, operation.id, { ...current?.fields, ...operation.fields }, false);
    }
    return { status: 'applied' };
  }

  /**
   * What an Item's operation does besides setting its fields (#256); `undefined` when the Item stays
   * taken back: still deleted, but the × undone brings the change too.
   */
  private itemOperation(operation: PushedOperation): PushedOperation | undefined {
    this.changeTakenBack(operation);
    const current = this.stored.get(key('item', operation.id));
    if (operation.op === 'upsert' && this.takenBack.has(operation.id)) {
      this.write('item', operation.id, { ...current?.fields, ...operation.fields }, true);
      return undefined;
    }
    return current?.deleted === true ? operation : this.typedOrNot(operation, current);
  }

  /**
   * An Item × took back comes back when it is asked for by its name or the × is undone (`typed`),
   * or was bought (`done`); a Member's delete makes it deleted for good.
   */
  private changeTakenBack({ id, op, fields }: PushedOperation) {
    if (!this.takenBack.has(id)) return;
    const item = this.stored.get(key('item', id));
    if (item === undefined || this.gone('list', item.fields.listId)) return;
    if (op === 'delete') {
      this.takenBack.delete(id);
    } else if (fields?.typed !== undefined || fields?.done === true) {
      this.bringBack(id);
      if (fields.done === true) this.write('item', id, { ...item.fields, typed: true }, false);
    }
  }

  private bringBack(itemId: string) {
    this.takenBack.delete(itemId);
    this.write('item', itemId, this.stored.get(key('item', itemId))?.fields ?? {}, false);
  }

  /**
   * An Item is `typed` unless it was created, or opened again, for a Recipe; an open one stays what
   * it is. One added again (`done` with `typed`) loses its links if it was bought, else they are
   * sent again; one opened with neither `typed` nor `untick` (an older app) was typed.
   */
  private typedOrNot(operation: PushedOperation, current: StoredRow | undefined): PushedOperation {
    if (operation.op === 'delete') return operation;
    const { typed: given, untick, ...fields } = operation.fields ?? {};
    if (current === undefined)
      return { ...operation, fields: { ...fields, typed: given !== false } };
    const opens = current.fields.done === true && fields.done === false;
    const byAnOlderApp = opens && current.fields.typed === false && untick === undefined;
    const typed = given ?? (byAnOlderApp ? true : undefined);
    if (typed === undefined) return { ...operation, fields };
    if (fields.done !== undefined) {
      for (const link of this.linksOf(operation.id))
        this.put(link.table, link.id, link.fields, opens);
    }
    return { ...operation, fields: typed === true || opens ? { ...fields, typed } : fields };
  }

  /** Whether the Recipe was there and is deleted: then its links hold no Item. */
  private recipeDeleted(id: unknown): boolean {
    return this.stored.get(key('recipe', String(id)))?.deleted === true;
  }

  /** The Item's links, those to Recipes deleted since too. */
  private linksOf(itemId: string): StoredRow[] {
    return [...this.stored.values()].filter(
      (row) => row.table === 'item_recipe' && !row.deleted && row.fields.itemId === itemId,
    );
  }

  /** A link of an Item to a Recipe (#256): a delete is × on the Recipe's chip. */
  private applyToItemRecipe({ id, op, fields }: PushedOperation, current: StoredRow | undefined) {
    if (op === 'upsert') {
      const itemId = String(fields?.itemId ?? current?.fields.itemId);
      const item = this.stored.get(key('item', itemId));
      if (item === undefined || (item.deleted && !this.takenBack.has(itemId))) {
        return { status: 'ignored' };
      }
      if (this.gone('list', item.fields.listId)) return { status: 'ignored' };
      this.put('item_recipe', id, { ...current?.fields, ...fields }, false);
      if (item.deleted && !this.recipeDeleted(fields?.recipeId)) this.bringBack(itemId);
      return { status: 'applied' };
    }
    if (current === undefined || current.deleted) return { status: 'ignored' };
    this.put('item_recipe', id, current.fields, true);
    const itemId = String(current.fields.itemId);
    const item = this.stored.get(key('item', itemId));
    if (item === undefined || item.deleted) return { status: 'applied' };
    const linked = this.linksOf(itemId).some((link) => !this.recipeDeleted(link.fields.recipeId));
    const takesBack = !linked && item.fields.done !== true && item.fields.typed === false;
    if (takesBack) this.takenBack.add(itemId);
    // One that stays gets a new Version too: the device may have dropped its copy.
    this.put(
      'item',
      itemId,
      linked ? item.fields : { ...item.fields, typed: !takesBack },
      takesBack,
    );
    return { status: 'applied' };
  }

  /**
   * A Medicine (ticket #130): its name unique ignoring case among those not deleted
   * (`medicine.duplicate` on rename; a new one with a taken name is kept deleted); deleted, it stays a row with its name and `deleted: true`, never a
   * tombstone, and anything more on it is ignored.
   */
  private applyToMedicine(operation: PushedOperation, current: StoredRow | undefined) {
    if (current?.fields.deleted === true || (operation.op === 'delete' && current === undefined)) {
      return { status: 'ignored' };
    }
    if (operation.op === 'delete') {
      this.write('medicine', operation.id, { ...current?.fields, deleted: true }, false);
      return { status: 'applied' };
    }
    const name = operation.fields?.name;
    if (typeof name === 'string') {
      const taken = [...this.stored.values()].some(
        (row) =>
          row.table === 'medicine' &&
          row.id !== operation.id &&
          row.fields.deleted !== true &&
          medicineKey(String(row.fields.name)) === medicineKey(name),
      );
      if (taken && current !== undefined) {
        return { status: 'rejected', code: 'medicine.duplicate', params: {} };
      }
      if (taken) {
        // Both Members added the name offline: the second is kept deleted, so its doses stay.
        this.write('medicine', operation.id, { ...operation.fields, deleted: true }, false);
        return { status: 'ignored' };
      }
    }
    this.write(
      'medicine',
      operation.id,
      { deleted: false, ...current?.fields, ...operation.fields },
      false,
    );
    return { status: 'applied' };
  }

  /**
   * The server's clock as an ISO moment: the device's (faked in tests), and at least a millisecond
   * after the last one it gave, as two writes on the real server are never at the same instant.
   */
  private now(): string {
    this.lastStamp = Math.max(Date.now(), this.lastStamp + 1);
    return new Date(this.lastStamp).toISOString();
  }

  /** Whether the row is deleted, or was never there. */
  private gone(table: string, id: unknown): boolean {
    return typeof id !== 'string' || this.stored.get(key(table, id))?.deleted !== false;
  }

  /**
   * Soft-deletes the row and, as the server does in the same operation, the rows that go with it
   * (`CASCADES`), each with a new Version.
   */
  private delete(table: string, id: string) {
    this.write(table, id, this.stored.get(key(table, id))?.fields ?? {}, true);
    if (table === 'habit') this.countManually(id);
    if (table === 'kept_page') this.forgetKeptPage(id);
    for (const cascade of CASCADES.filter(({ parent }) => parent === table)) {
      for (const row of [...this.stored.values()]) {
        if (row.table === cascade.table && !row.deleted && row.fields[cascade.key] === id) {
          this.delete(row.table, row.id);
        }
      }
    }
    for (const detach of DETACHES.filter(({ parent }) => parent === table)) {
      for (const row of [...this.stored.values()]) {
        if (row.table === detach.table && !row.deleted && row.fields[detach.key] === id) {
          this.write(row.table, row.id, { ...row.fields, [detach.key]: null }, false);
        }
      }
    }
  }

  /** The Link of a deleted Kept page says nothing of one any more (`links.KeptPages`, #315). */
  private forgetKeptPage(id: string) {
    const linkId = String(this.stored.get(key('kept_page', id))?.fields.linkId);
    const link = this.stored.get(key('link', linkId));
    if (link === undefined || link.deleted) return;
    const none = { pageState: null, keptPosts: null, keptPictures: null, keptIncomplete: null };
    this.write('link', linkId, { ...link.fields, ...none }, false);
  }

  /**
   * Turns the live FROM_HABIT Goals counting the Habit into NUMBER Goals from 0 to their target, at
   * its live Check-ins in their year, before they go (`goals.GoalService.countManually`, #161).
   */
  private countManually(habitId: string) {
    const rows = [...this.stored.values()].filter((row) => !row.deleted);
    const days = rows
      .filter((row) => row.table === 'check_in' && row.fields.habitId === habitId)
      .map((row) => String(row.fields.day));
    for (const goal of rows) {
      if (goal.table !== 'goal' || goal.fields.habitId !== habitId) continue;
      this.write(
        'goal',
        goal.id,
        {
          ...goal.fields,
          progressKind: 'NUMBER',
          start: 0,
          current: days.filter((day) => dayParts(day).year === goal.fields.year).length,
          unit: null,
          habitId: null,
        },
        false,
      );
    }
  }

  /** Stores the row with a new Version, as it is: no table rule runs (a seeded row). */
  private put(table: string, id: string, fields: Record<string, unknown>, deleted: boolean) {
    this.version += 1;
    this.stored.set(key(table, id), { table, id, version: this.version, deleted, fields });
  }

  /** Stores the row as a write by a Member does, with the table rules the server applies. */
  private write(table: string, id: string, fields: Record<string, unknown>, deleted: boolean) {
    const before = this.stored.get(key(table, id));
    // Turned Done: created Done, or changed from open (ADR-0009).
    const repeating =
      table === 'item' &&
      !deleted &&
      before?.fields.done !== true &&
      fields.done === true &&
      typeof fields.repeat === 'string' &&
      typeof fields.dueDate === 'string';
    this.put(table, id, repeating ? { ...fields, repeat: null } : fields, deleted);
    if (repeating) this.addNextOccurrence(fields);
    if (
      table === 'list' &&
      before !== undefined &&
      before.fields.visibility !== 'PRIVATE' &&
      fields.visibility === 'PRIVATE'
    ) {
      this.clearAssignees(id);
    }
  }

  /**
   * A repeating Item turned Done hands its Repeat on to a new open Item with a server-made id, in
   * the same operation (ADR-0009), as the real server does: same List, text, Description,
   * Assignee, Repeat, time of day and Creator, created now, due on the old Due date advanced by
   * the Repeat until it is after today (the device's date stands in for the server's).
   */
  private addNextOccurrence(done: Record<string, unknown>) {
    const now = new Date();
    this.write(
      'item',
      crypto.randomUUID(),
      {
        listId: done.listId,
        text: done.text,
        categoryId: null,
        description: done.description ?? null,
        dueDate: nextDueDate(done.dueDate as string, done.repeat as string, now),
        dueTime: done.dueTime ?? null,
        repeat: done.repeat,
        assigneeId: done.assigneeId ?? null,
        done: false,
        doneById: null,
        doneAt: null,
        creatorId: done.creatorId,
        createdAt: now.toISOString(),
      },
      false,
    );
  }

  /**
   * Making a List Private removes the Assignee from every one of its Items in the same operation,
   * each with a new Version (spec #81), as the real server does; making it Shared again restores
   * nothing.
   */
  private clearAssignees(listId: string) {
    for (const item of [...this.stored.values()]) {
      if (item.table === 'item' && !item.deleted && item.fields.listId === listId) {
        this.write('item', item.id, { ...item.fields, assigneeId: null }, false);
      }
    }
  }
}

/**
 * The Due date (`YYYY-MM-DD`) of the next occurrence after one due on `dueDate`: advanced by the
 * Repeat, at least once, until it is after `now`'s day. A month or year step to a day the month
 * doesn't have lands on its last day, and the next step goes on from there.
 */
function nextDueDate(dueDate: string, repeat: string, now: Date): string {
  let next = dayParts(dueDate);
  const today = { year: now.getFullYear(), month: now.getMonth() + 1, day: now.getDate() };
  const order = (d: typeof next) => d.year * 10_000 + d.month * 100 + d.day;
  do {
    next = step(next, repeat);
  } while (order(next) <= order(today));
  return dayOf(new Date(next.year, next.month - 1, next.day));
}

/** One Repeat period on from a day. */
function step(
  { year, month, day }: { year: number; month: number; day: number },
  repeat: string,
): { year: number; month: number; day: number } {
  if (repeat === 'DAILY' || repeat === 'WEEKLY') {
    const date = new Date(Date.UTC(year, month - 1, day + (repeat === 'DAILY' ? 1 : 7)));
    return { year: date.getUTCFullYear(), month: date.getUTCMonth() + 1, day: date.getUTCDate() };
  }
  const months = (month - 1 + (repeat === 'MONTHLY' ? 1 : 12)) % 12;
  const nextYear = year + Math.floor((month - 1 + (repeat === 'MONTHLY' ? 1 : 12)) / 12);
  const lastDay = new Date(Date.UTC(nextYear, months + 1, 0)).getUTCDate();
  return { year: nextYear, month: months + 1, day: Math.min(day, lastDay) };
}

function key(table: string, id: string) {
  return `${table}/${id}`;
}

export const syncServer = new FakeSyncServer();

/** The connection is back: the app notices (browser `online` event) and sends what is waiting. */
export function reconnect() {
  syncServer.goOnline();
  window.dispatchEvent(new Event('online'));
}

/**
 * The server announces its latest Version on the live-update connection, once the app has made it,
 * as after a commit by the other Member: the app pulls.
 */
export async function announceChanges() {
  const sse = await liveUpdates();
  sse.emit('changed', JSON.stringify({ version: syncServer.latestVersion }));
}
