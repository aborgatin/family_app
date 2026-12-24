import { useSyncExternalStore } from 'react';
import { ApiError, asApiError, NETWORK_UNAVAILABLE, subscribeServerReachable } from '@/shared/api';
import { deviceValue } from '@/shared/deviceStorage';
import {
  completeVideos,
  deviceVideos,
  missingPieces,
  onKeptFilesCleared,
  pieceAt,
  pieceUrl,
} from '@/shared/files';
import { backoff } from '@/shared/retry';
import { readVideo } from './videosApi';

/*
 * The Device copies of Links' videos (spec #290): the videos a Member saved on this device, and the
 * queue of those still to be saved. One for the whole app, so it goes on whatever screen is open;
 * `DeviceVideoKeeper` runs it while a Member is logged in. Nothing here syncs: the server never
 * learns of it.
 */

/** The most fetched, held and kept at once. */
const PIECE = 2 * 1024 * 1024;

/** A video to save: its id and its size in bytes. */
interface QueuedVideo {
  videoId: string;
  size: number;
}

/** Why a video couldn't be saved. */
export type SaveFailure = 'noRoom' | 'failed';

export interface DeviceVideos {
  /** The complete copies on this device, each with its size; `undefined` until they are read. */
  copies: ReadonlyMap<string, number> | undefined;
  /** The videos to be saved, in order; the first is the one being saved. */
  queue: readonly QueuedVideo[];
  /** How much of the first is here, from 0 to 1. */
  part: number;
  /** The first waits for a connection. */
  paused: boolean;
  failures: ReadonlyMap<string, SaveFailure>;
}

const NOTHING: DeviceVideos = {
  copies: undefined,
  queue: [],
  part: 0,
  paused: false,
  failures: new Map(),
};

let state = NOTHING;
const listeners = new Set<() => void>();

function update(changes: Partial<DeviceVideos>) {
  state = { ...state, ...changes };
  listeners.forEach((listener) => {
    listener();
  });
}

function subscribe(listener: () => void) {
  listeners.add(listener);
  return () => {
    listeners.delete(listener);
  };
}

/** The Device copies and the queue, kept up to date. */
export function useDeviceVideos(): DeviceVideos {
  return useSyncExternalStore(subscribe, () => state);
}

/** The queue as this device remembers it: also after a restart, and in every tab. */
const QUEUE_KEY = 'family-app.videos-to-save';
const storedQueue = deviceValue(QUEUE_KEY);

// Also while nobody's queue runs: another Member's goes as this one logs in.
onKeptFilesCleared(() => {
  storedQueue.write(null);
});

function readQueue(): QueuedVideo[] {
  try {
    const stored: unknown = JSON.parse(storedQueue.read() ?? '[]');
    return Array.isArray(stored) ? stored.filter(isQueuedVideo) : [];
  } catch {
    return [];
  }
}

function isQueuedVideo(value: unknown): value is QueuedVideo {
  if (typeof value !== 'object' || value === null) return false;
  const { videoId, size } = value as Record<string, unknown>;
  return typeof videoId === 'string' && typeof size === 'number';
}

function setQueue(queue: readonly QueuedVideo[]) {
  storedQueue.write(queue.length === 0 ? null : JSON.stringify(queue));
  showQueue(queue);
}

function showQueue(queue: readonly QueuedVideo[]) {
  const firstBefore = state.queue[0]?.videoId;
  update({
    queue,
    // Another one's turn: nothing is known of it yet.
    ...(queue[0]?.videoId !== firstBefore && { part: 0, paused: false }),
  });
}

const isQueued = (videoId: string) => state.queue.some((video) => video.videoId === videoId);

function setFailure(videoId: string, failure?: SaveFailure) {
  const failures = new Map(state.failures);
  if (failure === undefined) failures.delete(videoId);
  else failures.set(videoId, failure);
  update({ failures });
}

/** Always from the store itself: the system may have dropped a copy meanwhile. */
async function readCopies() {
  const urls = await deviceVideos.urls();
  update({ copies: completeVideos(urls ?? []) });
}

/** The last forgetting: a save waits for it, or it would count pieces that are about to go. */
let forgetting = Promise.resolve();

/** Forgets the kept pieces of every video `keep` refuses. */
function forgetPiecesExcept(keep: (videoId: string) => boolean): Promise<void> {
  forgetting = forgetting.then(() =>
    deviceVideos.forgetExcept((url) => {
      const piece = pieceAt(url);
      return piece !== undefined && keep(piece.videoId);
    }),
  );
  return forgetting;
}

/** The save under way, to stop it. */
let saving: { videoId: string; controller: AbortController } | undefined;
/** Goes through the queue; none while no Member is logged in. */
let run: (() => void) | undefined;

function stopSaving(videoId?: string) {
  if (videoId === undefined || saving?.videoId === videoId) saving?.controller.abort();
}

/** Puts the video at the end of the queue; one that failed before keeps what is here of it. */
export function saveOnDevice(video: QueuedVideo) {
  setFailure(video.videoId);
  if (!isQueued(video.videoId)) setQueue([...state.queue, video]);
  run?.();
}

/** Takes the video off this device, whether saved, being saved or waiting; nobody else loses it. */
export async function removeFromDevice(videoId: string) {
  setQueue(state.queue.filter((video) => video.videoId !== videoId));
  stopSaving(videoId);
  await forgetPiecesExcept((kept) => kept !== videoId);
  await readCopies();
  run?.();
}

/** Takes every complete copy off this device; what is still to be saved goes on. */
export async function removeAllFromDevice() {
  const copies = state.copies ?? new Map<string, number>();
  await forgetPiecesExcept((videoId) => !copies.has(videoId));
  await readCopies();
}

/** The size of all the copies on this device together, in bytes; 0 without any. */
export function useDeviceVideosSize(): number {
  const { copies } = useDeviceVideos();
  return [...(copies?.values() ?? [])].reduce((sum, size) => sum + size, 0);
}

/** Keeps on this device, and in the queue, only these videos: the others are gone for the Member. */
export async function keepOnly(videoIds: ReadonlySet<string>) {
  if (state.queue.some(({ videoId }) => !videoIds.has(videoId))) {
    setQueue(state.queue.filter(({ videoId }) => videoIds.has(videoId)));
  }
  if (saving !== undefined && !videoIds.has(saving.videoId)) stopSaving();
  await forgetPiecesExcept((videoId) => videoIds.has(videoId));
  await readCopies();
  run?.();
}

type Outcome = 'saved' | 'stopped' | 'paused' | SaveFailure;

/** Answers of a server that is being updated: it is back in a moment. */
const COMING_BACK = [502, 503, 504];

/** Fetches and keeps what is missing of the video, piece by piece; `onPiece` after each. */
async function save(
  { videoId, size }: QueuedVideo,
  signal: AbortSignal,
  onPiece: () => void,
): Promise<Outcome> {
  await forgetting;
  const kept = await deviceVideos.urls();
  if (kept === undefined) return 'failed';
  const missing = missingPieces(videoId, size, kept, PIECE);
  let left = missing.reduce((sum, { start, end }) => sum + end - start + 1, 0);
  const show = () => {
    if (state.queue[0]?.videoId === videoId) update({ part: 1 - left / size });
  };
  show();
  try {
    for (const piece of missing) {
      const length = piece.end - piece.start + 1;
      const fits = await deviceVideos.fetch(pieceUrl(piece), async () => {
        const response = await readVideo(videoId, piece.start, piece.end, signal);
        const bytes = await bytesOf(response);
        if (signal.aborted) return undefined;
        if (bytes.byteLength !== length) throw new ApiError(0, 'unknown');
        return new Response(bytes, {
          headers: { 'Content-Type': response.headers.get('Content-Type') ?? 'video/mp4' },
        });
      });
      if (signal.aborted) return 'stopped';
      if (!fits) return 'noRoom';
      left -= length;
      onPiece();
      if (state.paused) update({ paused: false });
      show();
    }
    return 'saved';
  } catch (failure: unknown) {
    if (signal.aborted) return 'stopped';
    const { code, status } = asApiError(failure);
    // Without a session, as without a connection, the others would fail too.
    const wait = code === NETWORK_UNAVAILABLE || status === 401 || COMING_BACK.includes(status);
    return wait ? 'paused' : 'failed';
  }
}

/** The body can break off too, as when the phone goes to sleep. */
async function bytesOf(response: Response): Promise<ArrayBuffer> {
  try {
    return await response.arrayBuffer();
  } catch {
    throw new ApiError(0, NETWORK_UNAVAILABLE);
  }
}

/**
 * Calls `work` once no other tab of the app is at it, and keeps the others from it until `ended`:
 * two tabs would save the same video twice. A browser without locks calls it at once.
 */
function inOneTab(work: () => void, ended: AbortSignal) {
  const { locks } = navigator as { locks?: LockManager };
  if (locks === undefined) {
    work();
    return;
  }
  const untilEnded = () =>
    new Promise<void>((resolve) => {
      if (ended.aborted) {
        resolve();
        return;
      }
      ended.addEventListener('abort', () => {
        resolve();
      });
      work();
    });
  // Ended while still waiting for the other tab: nothing to do any more.
  locks.request('family-app.save-videos', { signal: ended }, untilEnded).catch(() => undefined);
}

/**
 * Runs the queue until the returned function is called, which leaves it, and what is on the device,
 * for the next time. One that waits for a connection goes on once the server is reachable again (the
 * sync engine finds out) or the app comes to the foreground, and is tried after 5 seconds doubling
 * to 5 minutes. One tab saves at a time; the others follow its queue.
 */
export function startDeviceVideos(): () => void {
  const retry = backoff(5000, 5 * 60_000);
  const ended = new AbortController();
  let stopped = false;
  // A function: across an `await`, TypeScript would take the variable for unchanged.
  const isStopped = () => stopped;
  let running = false;

  async function goThrough() {
    if (running || stopped) return;
    running = true;
    retry.cancel();
    for (let video = state.queue[0]; video !== undefined; video = state.queue[0]) {
      const { videoId } = video;
      const controller = new AbortController();
      saving = { videoId, controller };
      const outcome = await save(video, controller.signal, retry.worked);
      if (isStopped()) return;
      saving = undefined;
      if (outcome === 'paused') {
        update({ paused: true });
        retry.failed(goOn);
        break;
      }
      retry.worked();
      if (outcome === 'stopped') {
        // A piece may have been on its way in when the rest of it was forgotten.
        await forgetPiecesExcept((kept) => kept !== videoId || isQueued(videoId));
      } else {
        if (outcome === 'noRoom') await forgetPiecesExcept((kept) => kept !== videoId);
        await readCopies();
        if (isStopped()) return;
        if (outcome !== 'saved' && isQueued(videoId)) setFailure(videoId, outcome);
        setQueue(state.queue.filter((queued) => queued.videoId !== videoId));
      }
      if (isStopped()) return;
    }
    running = false;
  }
  const goOn = () => void goThrough();

  async function begin() {
    setQueue(readQueue());
    // What is left of a save that failed and wasn't tried again only takes room.
    const urls = await deviceVideos.urls();
    if (isStopped()) return;
    // Not read, for once: nothing says then what is complete.
    if (urls !== undefined) {
      const complete = completeVideos(urls);
      await forgetPiecesExcept((videoId) => complete.has(videoId) || isQueued(videoId));
      if (isStopped()) return;
    }
    await readCopies();
    if (isStopped()) return;
    inOneTab(() => {
      run = goOn;
      goOn();
    }, ended.signal);
  }
  void begin();

  const unsubscribeReachable = subscribeServerReachable((reachable) => {
    if (reachable) run?.();
  });
  const unsubscribeCleared = onKeptFilesCleared(() => {
    setQueue([]);
    stopSaving();
    update({ copies: new Map(), failures: new Map() });
  });
  // The system may have made room while the app was away, and cut off a save.
  const onVisible = () => {
    if (document.visibilityState !== 'visible') return;
    void readCopies();
    run?.();
  };
  document.addEventListener('visibilitychange', onVisible);
  // Another tab changed the queue: it saved the first one, or its Member asked or cancelled there.
  const onStored = ({ key }: StorageEvent) => {
    if (key !== QUEUE_KEY) return;
    showQueue(readQueue());
    if (saving !== undefined && !isQueued(saving.videoId)) stopSaving();
    void readCopies();
    run?.();
  };
  window.addEventListener('storage', onStored);

  return () => {
    stopped = true;
    ended.abort();
    run = undefined;
    retry.cancel();
    stopSaving();
    saving = undefined;
    unsubscribeReachable();
    unsubscribeCleared();
    document.removeEventListener('visibilitychange', onVisible);
    window.removeEventListener('storage', onStored);
    state = NOTHING;
  };
}

/** Whether this page can keep videos and play them from the device: it is under the service worker. */
export function useCanKeepVideos(): boolean {
  return useSyncExternalStore(subscribeToWorker, hasWorker);
}

// Optional on both levels: a browser without service workers, or a page that isn't secure.
const worker = () =>
  (navigator as { serviceWorker?: Partial<ServiceWorkerContainer> }).serviceWorker;

function hasWorker(): boolean {
  return typeof caches !== 'undefined' && worker()?.controller != null;
}

function subscribeToWorker(listener: () => void) {
  worker()?.addEventListener?.('controllerchange', listener);
  return () => {
    worker()?.removeEventListener?.('controllerchange', listener);
  };
}
