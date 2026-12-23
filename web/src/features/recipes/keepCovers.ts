import { asApiError, NETWORK_UNAVAILABLE, subscribeServerReachable } from '@/shared/api';
import { recipeCovers } from '@/shared/files';
import { backoff } from '@/shared/retry';
import { arrived, isAwaited, releasePictures } from './coverPictures';
import { coverUrl, downloadCover } from './coversApi';

/**
 * Keeps on this device the covers `want` was last called with, and no others (ADR-0016): fetches
 * those it hasn't got, one at a time, one a screen is waiting for first, and never one it has. What
 * couldn't be fetched is tried again as soon as the server is back (the sync engine finds out, also
 * on coming to the foreground), and after 5 seconds doubling to 5 minutes. `stop` ends it, keeping what is kept.
 */
export function keepCovers() {
  /** `undefined` before the first `want` and after `stop`. */
  let wanted: ReadonlySet<string> | undefined;
  // A function: across an `await`, TypeScript would take the variable for unchanged.
  const wantedNow = () => wanted;
  let running = false;
  const retry = backoff(5000, 5 * 60_000);

  async function run() {
    if (running) return;
    running = true;
    retry.cancel();
    let covers = wantedNow();
    let complete = true;
    while (covers !== undefined) {
      complete = await round(covers);
      const now = wantedNow();
      if (now === covers) break;
      covers = now;
    }
    running = false;
    if (covers === undefined) return;
    if (complete) retry.worked();
    else retry.failed(() => void run());
  }

  /** Answers whether nothing is left to try again; ends early once other covers are wanted. */
  async function round(covers: ReadonlySet<string>): Promise<boolean> {
    const urls = new Set([...covers].map(coverUrl));
    releasePictures((coverId) => covers.has(coverId));
    await recipeCovers.forgetExcept((url) => urls.has(url));
    const kept = await recipeCovers.urls();
    // Nothing can be kept in this browser: the default pictures stay.
    if (kept === undefined) return true;
    const missing = [...covers].filter((coverId) => !kept.includes(coverUrl(coverId)));
    let complete = true;
    while (missing.length > 0 && wantedNow() === covers) {
      const [coverId] = missing.splice(Math.max(missing.findIndex(isAwaited), 0), 1);
      if (coverId === undefined) break;
      try {
        const fits = await recipeCovers.fetch(coverUrl(coverId), async () => {
          const response = await downloadCover(coverId);
          return wantedNow()?.has(coverId) === true ? response : undefined;
        });
        if (!fits) return false;
        arrived(coverId);
      } catch (failure: unknown) {
        complete = false;
        const { code, status } = asApiError(failure);
        // No connection, or no session: the others would fail too.
        if (code === NETWORK_UNAVAILABLE || status === 401) break;
      }
    }
    return complete;
  }

  const unsubscribe = subscribeServerReachable((reachable) => {
    if (reachable) void run();
  });

  return {
    want(coverIds: readonly string[]) {
      wanted = new Set(coverIds);
      void run();
    },
    stop() {
      wanted = undefined;
      retry.cancel();
      unsubscribe();
      releasePictures(() => false);
    },
  };
}
