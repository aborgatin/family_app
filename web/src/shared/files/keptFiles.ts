/*
 * Files kept on this device (spec #128 "Web caching", ADR-0016), each under the address it was
 * downloaded from, in named Cache Storage caches: one for each kind of file, so what one kind
 * forgets never touches another. All go on logout (`clearKeptFiles`). Without Cache Storage (an old
 * browser, a private window that refuses it) nothing is kept, and nothing here fails.
 */

/** Bumped by `clearKeptFiles`: a download from before it is not kept any more. */
let cleared = 0;
const clearedListeners = new Set<() => void>();

/** Calls `listener` as every kept file is about to go (logout), so nothing goes on fetching more. */
export function onKeptFilesCleared(listener: () => void): () => void {
  clearedListeners.add(listener);
  return () => {
    clearedListeners.delete(listener);
  };
}

/** The files of one kind kept on this device. */
export class KeptFiles {
  constructor(readonly cacheName: string) {}

  /** The kept response of the file at `url`, if this device has it. */
  async get(url: string): Promise<Response | undefined> {
    const cache = await this.open();
    return cache?.match(url).catch(() => undefined);
  }

  /** Keeps a copy of the file's response (its body is read here: pass a clone). */
  async keep(url: string, response: Response): Promise<void> {
    await this.put(url, response).catch(() => undefined);
  }

  /**
   * Downloads the file and keeps it, whole or not at all; `false` when this device has no room for
   * it. Rejects as `download` does, and when the file can't be kept for another reason. `download`
   * may answer `undefined`, that it isn't wanted any more; neither is one that arrives after a
   * logout.
   */
  async fetch(url: string, download: () => Promise<Response | undefined>): Promise<boolean> {
    const before = cleared;
    const response = await download();
    if (response === undefined || before !== cleared) return true;
    return this.put(url, response);
  }

  /** The addresses of the files kept now; `undefined` where nothing can be kept. */
  async urls(): Promise<string[] | undefined> {
    const cache = await this.open();
    const requests = await cache?.keys().catch(() => undefined);
    return requests?.map(({ url }) => url);
  }

  /** Forgets the file at `url`. */
  async forget(url: string): Promise<void> {
    const cache = await this.open();
    await cache?.delete(url).catch(() => undefined);
  }

  /** Forgets every kept file whose address (absolute) `keep` refuses. */
  async forgetExcept(keep: (url: string) => boolean): Promise<void> {
    const urls = (await this.urls()) ?? [];
    await Promise.all(urls.filter((url) => !keep(url)).map((url) => this.forget(url)));
  }

  /** Forgets every kept file. */
  async clear(): Promise<void> {
    try {
      if (typeof caches !== 'undefined') await caches.delete(this.cacheName);
    } catch {
      // Nothing kept, or nothing to clear.
    }
  }

  private async open(): Promise<Cache | undefined> {
    try {
      return typeof caches === 'undefined' ? undefined : await caches.open(this.cacheName);
    } catch {
      return undefined;
    }
  }

  private async put(url: string, response: Response): Promise<boolean> {
    const cache = await this.open();
    if (cache === undefined) throw new Error('No Cache Storage to keep the file in');
    try {
      await cache.put(url, response);
      return true;
    } catch (failure: unknown) {
      if (failure instanceof DOMException && failure.name === 'QuotaExceededError') return false;
      throw failure;
    }
  }
}

/** The files of Documents a Member has opened, so they open again offline. */
export const openedDocuments = new KeptFiles('family-app-documents');

/** The covers of all Recipes, fetched ahead of time. */
export const recipeCovers = new KeptFiles('family-app-recipe-covers');

/** The pictures of Links' Kept pages a Member has seen, so they show again offline. */
export const postPictures = new KeptFiles('family-app-post-pictures');

/** The pieces of Device copies (`videoPieces.ts`), only of the videos a Member saved here. */
export const deviceVideos = new KeptFiles('family-app-device-videos');

/** Forgets every file kept on this device (logout), and any still being fetched. */
export async function clearKeptFiles(): Promise<void> {
  cleared += 1;
  clearedListeners.forEach((listener) => {
    listener();
  });
  await Promise.all(
    [openedDocuments, recipeCovers, postPictures, deviceVideos].map((files) => files.clear()),
  );
}
