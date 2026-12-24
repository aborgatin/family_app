/*
 * A Device copy (spec #290) is kept in pieces, as a video can be too large to hold whole. Each piece
 * is a response of its own in Cache Storage, and its address says all there is to know of it: the
 * video, its first and last byte, and the video's size. So the addresses alone tell whether a copy is
 * complete. The app writes the pieces; the service worker plays them. Pure, for both.
 */

/** Where Device copies are played from; only the service worker answers here. */
export const DEVICE_VIDEOS = '/device-videos/';

/** Bytes `start` to `end`, both included, of a video of `size` bytes. */
export interface VideoPiece {
  videoId: string;
  start: number;
  end: number;
  size: number;
}

/** Where the player reads the video's Device copy. */
export function deviceVideoUrl(videoId: string): string {
  return DEVICE_VIDEOS + encodeURIComponent(videoId);
}

/** The video a player asks for at this path; `undefined` for any other path. */
export function videoAtPath(path: string): string | undefined {
  const id = /^\/device-videos\/([^/]+)$/.exec(path)?.[1];
  return id === undefined ? undefined : decodeURIComponent(id);
}

/** What the piece is kept under. */
export function pieceUrl({ videoId, start, end, size }: VideoPiece): string {
  return `${deviceVideoUrl(videoId)}/${String(start)}-${String(end)}-of-${String(size)}`;
}

/** The piece kept under this address (absolute); `undefined` for any other. */
export function pieceAt(url: string): VideoPiece | undefined {
  const match = /^\/device-videos\/([^/]+)\/(\d+)-(\d+)-of-(\d+)$/.exec(new URL(url).pathname);
  if (match === null) return undefined;
  const [, id = '', start, end, size] = match;
  return {
    videoId: decodeURIComponent(id),
    start: Number(start),
    end: Number(end),
    size: Number(size),
  };
}

type KeptPiece = VideoPiece & { url: string };

/** The pieces of the video among the addresses, in order. */
function piecesOf(videoId: string, urls: readonly string[]): KeptPiece[] {
  return urls
    .flatMap((url) => {
      const piece = pieceAt(url);
      return piece?.videoId === videoId ? [{ ...piece, url }] : [];
    })
    .sort((a, b) => a.start - b.start);
}

/** What is still to be fetched of a video of `size` bytes, each piece `length` bytes at most. */
export function missingPieces(
  videoId: string,
  size: number,
  keptUrls: readonly string[],
  length: number,
): VideoPiece[] {
  const missing: VideoPiece[] = [];
  let next = 0;
  const fillTo = (until: number) => {
    for (; next < until; next = Math.min(next + length, until)) {
      missing.push({ videoId, start: next, end: Math.min(next + length, until) - 1, size });
    }
  };
  for (const piece of piecesOf(videoId, keptUrls)) {
    fillTo(piece.start);
    next = Math.max(next, piece.end + 1);
  }
  fillTo(size);
  return missing;
}

/** The videos of which every piece is there, with their sizes. */
export function completeVideos(keptUrls: readonly string[]): Map<string, number> {
  const complete = new Map<string, number>();
  const sizes = new Map<string, number>();
  const pieces = keptUrls.flatMap((url) => pieceAt(url) ?? []);
  for (const { videoId, start, end, size } of pieces.sort((a, b) => a.start - b.start)) {
    const until = sizes.get(videoId) ?? 0;
    if (start !== until) continue;
    sizes.set(videoId, end + 1);
    if (end + 1 === size) complete.set(videoId, size);
  }
  return complete;
}

/** What to answer a player: the parts of kept pieces to send, one after another. */
export interface RangeAnswer {
  status: 200 | 206 | 404 | 416;
  /** The `Content-Range` header. */
  contentRange?: string;
  length: number;
  /** Bytes `from` to `to`, both included and counted within the piece kept under `url`. */
  parts: { url: string; from: number; to: number }[];
}

/**
 * Answers the `Range` header of a request for the video's Device copy, as a server would. A header
 * that is no single byte range counts as none: the whole video.
 */
export function readRange(
  videoId: string,
  range: string | null,
  keptUrls: readonly string[],
): RangeAnswer {
  const size = completeVideos(keptUrls).get(videoId);
  if (size === undefined) return { status: 404, length: 0, parts: [] };
  const asked = bytesAsked(range, size);
  if (asked !== undefined && asked.start >= size) {
    return { status: 416, contentRange: `bytes */${String(size)}`, length: 0, parts: [] };
  }
  const { start, end } = asked ?? { start: 0, end: size - 1 };
  const parts = piecesOf(videoId, keptUrls)
    .filter((piece) => piece.start <= end && piece.end >= start)
    .map((piece) => ({
      url: piece.url,
      from: Math.max(start, piece.start) - piece.start,
      to: Math.min(end, piece.end) - piece.start,
    }));
  const length = end - start + 1;
  return asked === undefined
    ? { status: 200, length, parts }
    : {
        status: 206,
        contentRange: `bytes ${String(start)}-${String(end)}/${String(size)}`,
        length,
        parts,
      };
}

function bytesAsked(
  range: string | null,
  size: number,
): { start: number; end: number } | undefined {
  const match = /^bytes=(\d*)-(\d*)$/.exec(range ?? '');
  if (match === null) return undefined;
  const [, first = '', last = ''] = match;
  if (first === '') {
    // The last so many bytes.
    return last === ''
      ? undefined
      : { start: last === '0' ? size : Math.max(0, size - Number(last)), end: size - 1 };
  }
  const start = Number(first);
  if (last === '') return { start, end: size - 1 };
  return Number(last) < start ? undefined : { start, end: Math.min(Number(last), size - 1) };
}
