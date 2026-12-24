import { useSyncExternalStore } from 'react';
import { holdUpdate } from '@/shared/pwa';
import { onPulled } from './engine';
import type { SyncedTable } from './localStore';
import { deleteRow } from './rows';
import { dismissSaveRejection } from './saveRejection';

/*
 * A delete the Member can undo for 7 seconds (spec #285): the server's delete is final, so until
 * then nothing is written, not even locally; the row is only left out by whoever reads it
 * (`useDeferredDeleteIds`). One at a time, app-wide and in memory: it outlives the screen it was
 * made on, and closing the app or logging out drops it, so the row stays. An update's own reload
 * waits for it (`holdUpdate`).
 */

/** How long a deferred delete can be undone. */
const UNDO_MS = 7_000;

/** A row the Member deleted that can still be undone. */
export interface DeferredDelete {
  table: SyncedTable;
  id: string;
  /** What the message about it calls the row. */
  name: string;
}

interface State {
  waiting: DeferredDelete | undefined;
  /** The waiting row, and those just deleted, until the screens can't show an old copy of them. */
  hiddenIds: ReadonlySet<string>;
}

const NOTHING: State = { waiting: undefined, hiddenIds: new Set() };

let state = NOTHING;
/** When the waiting delete can no longer be undone (ms, the device's clock). */
let until = 0;
let timer: ReturnType<typeof setTimeout> | undefined;
const nothingHeld = () => {};
/** Lets an update of the app reload the page again: a reload would drop the waiting delete. */
let releaseUpdate = nothingHeld;
const listeners = new Set<() => void>();

function set(next: State) {
  state = next;
  listeners.forEach((listener) => {
    listener();
  });
}

/** Deletes the row in 7 seconds, unless undone; a delete still waiting is finished at once. */
export function deferDelete(row: DeferredDelete): void {
  finishDelete();
  // The Member is making the next change now, not when the time is up.
  dismissSaveRejection();
  until = Date.now() + UNDO_MS;
  releaseUpdate = holdUpdate();
  document.addEventListener('visibilitychange', onVisibilityChange);
  finishWhenDue();
  set({ waiting: row, hiddenIds: new Set([...state.hiddenIds, row.id]) });
}

/** «Отменить»: nothing was written, so the row is back as it was. */
export function undoDelete(): void {
  const { waiting } = state;
  if (waiting === undefined) return;
  stopWaiting();
  set({ waiting: undefined, hiddenIds: without(waiting.id) });
  releaseUpdate();
}

/** Deletes the waiting row now, through the Outbox: the time is up, or the Member won't undo it. */
export function finishDelete(): void {
  const { waiting } = state;
  if (waiting === undefined) return;
  stopWaiting();
  set({ ...state, waiting: undefined });
  // Held until the delete is written, whatever is dropped meanwhile.
  const release = releaseUpdate;
  releaseUpdate = nothingHeld;
  void deleteAndUnhide(waiting, release);
}

/** Forgets the waiting delete, so the row stays (the app closes, the Member logs out). */
export function dropDeferredDelete(): void {
  stopWaiting();
  set(NOTHING);
  releaseUpdate();
}

async function deleteAndUnhide({ table, id }: DeferredDelete, release: () => void) {
  const unhide = () => {
    set({ ...state, hiddenIds: without(id) });
  };
  try {
    await deleteRow(table, id, { madeEarlier: true });
  } catch {
    // The store can't be written (the device is full): nothing was deleted, so the row is back.
    unhide();
    return;
  } finally {
    release();
  }
  // Screens hear of the local delete a moment later, so the row stays hidden until the next pull.
  // After a rejection that pull is the one that brings the row back.
  const stop = onPulled(() => {
    stop();
    unhide();
  });
}

function without(id: string): ReadonlySet<string> {
  return new Set([...state.hiddenIds].filter((hidden) => hidden !== id));
}

/** Finishes the delete when its time is up, now if it already is. */
function finishWhenDue() {
  clearTimeout(timer);
  const left = until - Date.now();
  if (left <= 0) finishDelete();
  else timer = setTimeout(finishDelete, Math.min(left, UNDO_MS));
}

function stopWaiting() {
  clearTimeout(timer);
  document.removeEventListener('visibilitychange', onVisibilityChange);
}

/** A phone stops the timer while the app is in the background; the time goes on. */
function onVisibilityChange() {
  if (document.visibilityState === 'visible') finishWhenDue();
}

function subscribe(listener: () => void) {
  listeners.add(listener);
  return () => {
    listeners.delete(listener);
  };
}

/** The delete that can still be undone, for the one app-level place that offers it. */
export function useDeferredDelete(): DeferredDelete | undefined {
  return useSyncExternalStore(subscribe, () => state.waiting);
}

/**
 * The ids of the rows to leave out (of every table: ids are UUIDs), for the data hook of a table
 * whose deletes are deferred.
 */
export function useDeferredDeleteIds(): ReadonlySet<string> {
  return useSyncExternalStore(subscribe, () => state.hiddenIds);
}
