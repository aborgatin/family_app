import { http, HttpResponse } from 'msw';
import { afterEach } from 'vitest';
import { fakeCaches } from './cacheStorage';
import { server } from './server';

/*
 * Device copies of Links' videos (spec #290): a browser whose service worker can play them, and a
 * server that gives a video by byte ranges.
 */

/** The cache that keeps the pieces of Device copies. */
export const VIDEO_CACHE = 'family-app-device-videos';

export const MEGABYTE = 1024 * 1024;

/** The most the app asks for at once. */
export const PIECE = 2 * MEGABYTE;

let installed = false;

/** The page is under a service worker, as an installed app is; jsdom has none. */
export function installWorker() {
  const container = Object.assign(new EventTarget(), { controller: {} });
  Object.defineProperty(navigator, 'serviceWorker', { configurable: true, value: container });
  installed = true;
}

afterEach(() => {
  if (!installed) return;
  installed = false;
  Reflect.deleteProperty(navigator, 'serviceWorker');
});

/** Keeps a whole copy of a video of `size` bytes on this device, as a save before would have. */
export async function keepDeviceCopy(videoId: string, size: number) {
  await keepPiece(videoId, 0, size - 1, size);
}

export async function keepPiece(videoId: string, start: number, end: number, size: number) {
  const cache = await fakeCaches.open(VIDEO_CACHE);
  await cache.put(
    `/device-videos/${videoId}/${String(start)}-${String(end)}-of-${String(size)}`,
    new Response('piece', { headers: { 'Content-Type': 'video/mp4' } }),
  );
}

/** The videos of which anything is on this device, each with the pieces' first bytes, in MB. */
export function keptPieces(): Record<string, number[]> {
  const kept: Record<string, number[]> = {};
  for (const url of fakeCaches.urls(VIDEO_CACHE)) {
    const [, videoId = '', start] = /device-videos\/([^/]+)\/(\d+)-/.exec(url) ?? [];
    (kept[videoId] ??= []).push(Number(start) / MEGABYTE);
  }
  return kept;
}

/**
 * The server's videos, by id with their sizes. `reads` are the parts asked for, as `v1 0` (the
 * first byte, in MB).
 */
export function rangesServer(sizes: Record<string, number>) {
  const reads: string[] = [];
  let failure: { status: number; code: string } | undefined;
  let gate: { after: number; open: Promise<void>; release: () => void } | undefined;
  server.use(
    http.get('/api/links/videos/:videoId', async ({ params, request }) => {
      const videoId = String(params.videoId);
      const [, first, last] = /^bytes=(\d+)-(\d+)$/.exec(request.headers.get('Range') ?? '') ?? [];
      const size = sizes[videoId];
      if (size === undefined || first === undefined || last === undefined) {
        return HttpResponse.json({ code: 'link.video_not_found', params: {} }, { status: 404 });
      }
      const start = Number(first);
      const end = Math.min(Number(last), size - 1);
      // The player's own question (`checkVideo`) is no part of a save.
      if (end > 0) reads.push(`${videoId} ${String(start / MEGABYTE)}`);
      if (gate !== undefined && reads.length > gate.after) await gate.open;
      if (failure !== undefined) {
        return HttpResponse.json({ code: failure.code, params: {} }, { status: failure.status });
      }
      return new HttpResponse(new Uint8Array(end - start + 1), {
        status: 206,
        headers: {
          'Content-Type': 'video/mp4',
          'Content-Range': `bytes ${String(start)}-${String(end)}/${String(size)}`,
        },
      });
    }),
  );
  return {
    reads,
    /** The server holds back every part after the first `after`, until the returned function is called. */
    holdAfter(after: number): () => void {
      let release = () => {};
      const open = new Promise<void>((resolve) => {
        release = resolve;
      });
      gate = { after, open, release };
      return () => {
        gate = undefined;
        release();
      };
    },
    failWith(status: number, code: string) {
      failure = { status, code };
    },
    work() {
      failure = undefined;
    },
  };
}
