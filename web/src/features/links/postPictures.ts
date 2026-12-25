import { useEffect, useState } from 'react';
import {
  api,
  ApiError,
  asApiError,
  NETWORK_UNAVAILABLE,
  subscribeServerReachable,
} from '@/shared/api';
import { postPictures } from '@/shared/files';
import { backoff } from '@/shared/retry';
import { postPictureUrl } from './keptPagesApi';

/*
 * The pictures of Kept pages on show (spec #305, ticket #311): each from this device once it was
 * seen here, else from the server, which it is then kept from. Never fetched ahead for later.
 */

/**
 * A picture on show: where to read it from; `waiting`, not on this device and to come with the
 * connection; or `gone`, the server doesn't give it.
 */
export type PostPicture = { src: string } | 'waiting' | 'gone';

/** Answers of a server that is being updated: it is back in a moment. */
const COMING_BACK = [502, 503, 504];

/** Whether the picture may still come: no connection, no session, or the server is away. */
function mayCome(failure: unknown): boolean {
  const { code, status } = asApiError(failure);
  return code === NETWORK_UNAVAILABLE || status === 401 || COMING_BACK.includes(status);
}

/** Forgets the pictures kept on this device but these. */
export async function keepOnlyPictures(pictureIds: ReadonlySet<string>): Promise<void> {
  const urls = new Set(
    [...pictureIds].map((id) => new URL(postPictureUrl(id), window.location.origin).href),
  );
  await postPictures.forgetExcept((url) => urls.has(url));
}

/**
 * The picture from this device, else from the server, and then kept here if it can be, while it is
 * `wanted`: it isn't when its screen, maybe with its Link, went before it arrived.
 */
async function readPicture(pictureId: string, wanted: () => boolean): Promise<Blob> {
  const url = postPictureUrl(pictureId);
  const kept = await postPictures.get(url);
  if (kept !== undefined) return kept.blob();
  const downloading = api.file(url);
  // It shows also where nothing can be kept; one that arrives after a logout isn't.
  await postPictures
    .fetch(url, async () => {
      const response = await downloading;
      return wanted() ? response.clone() : undefined;
    })
    .catch(() => undefined);
  const response = await downloading;
  // The connection can break off in the middle of it too.
  return response.blob().catch(() => {
    throw new ApiError(0, NETWORK_UNAVAILABLE);
  });
}

/**
 * Reads the pictures `want` names, each once. One that waits is tried again as soon as the server is
 * reachable (the sync engine finds out), and after 5 seconds doubling to 5 minutes.
 */
function pictureReader() {
  const wanted = new Set<string>();
  const reading = new Set<string>();
  const pictures = new Map<string, PostPicture>();
  const retry = backoff(5000, 5 * 60_000);
  let show: ((pictures: ReadonlyMap<string, PostPicture>) => void) | undefined;

  async function read(pictureId: string) {
    const showing = show;
    if (showing === undefined || reading.has(pictureId)) return;
    reading.add(pictureId);
    let picture: PostPicture;
    try {
      const blob = await readPicture(pictureId, () => showing === show);
      picture = { src: URL.createObjectURL(blob) };
    } catch (failure: unknown) {
      picture = mayCome(failure) ? 'waiting' : 'gone';
    }
    if (showing !== show) {
      // Stopped meanwhile.
      if (typeof picture === 'object') URL.revokeObjectURL(picture.src);
      return;
    }
    reading.delete(pictureId);
    pictures.set(pictureId, picture);
    showing(new Map(pictures));
    if (picture === 'waiting') retry.failed(readWaiting);
    else retry.worked();
  }

  function readWaiting() {
    for (const [pictureId, picture] of pictures) {
      if (picture === 'waiting') void read(pictureId);
    }
  }

  return {
    want: (pictureId: string) => {
      if (wanted.has(pictureId)) return;
      wanted.add(pictureId);
      void read(pictureId);
    },
    /** Shows by `onChange` what was wanted so far and from now on; the answer stops it. */
    start(onChange: (pictures: ReadonlyMap<string, PostPicture>) => void) {
      // Its own function: a read from before a stop finds another one here.
      show = (read) => {
        onChange(read);
      };
      wanted.forEach((pictureId) => void read(pictureId));
      const unsubscribe = subscribeServerReachable((reachable) => {
        if (reachable) readWaiting();
      });
      return () => {
        show = undefined;
        unsubscribe();
        retry.cancel();
        reading.clear();
        for (const picture of pictures.values()) {
          if (typeof picture === 'object') URL.revokeObjectURL(picture.src);
        }
        pictures.clear();
      };
    },
  };
}

const NONE: ReadonlyMap<string, PostPicture> = new Map();

/**
 * The pictures of Kept pages a screen shows, by id: `want` one as soon as it is about to be seen;
 * it is in `pictures` once it is known how it shows. Let go when the screen goes.
 */
export function usePostPictures() {
  const [pictures, setPictures] = useState(NONE);
  const [reader] = useState(pictureReader);
  useEffect(() => reader.start(setPictures), [reader]);
  return { pictures, want: reader.want };
}
