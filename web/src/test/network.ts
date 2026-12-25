/*
 * The test network, like a phone's signal: `network.goOffline()` makes every request fail like a
 * lost network (fetch rejects with a TypeError), whichever MSW handler would have answered it, so
 * an "offline" test can't pass because some endpoint still answered. `setup.ts` installs it for
 * every test and goes back online after each.
 *
 *   network.goOffline();   // no signal: every request fails
 *   network.goOnline();    // the server answers again (the app notices on its next request)
 *   await network.answered();   // all that was asked has its answer: none comes after goOffline()
 *
 * To fail only the sync API while the rest answers, say so: `syncServer.failSyncOnly()`.
 */

import { waitFor } from '@testing-library/react';
import { encodeMultipart } from './multipart';

let offline = false;
/** The requests on their way. */
let asked = 0;

export const network = {
  get offline(): boolean {
    return offline;
  },
  goOffline() {
    offline = true;
  },
  goOnline() {
    offline = false;
  },
  /**
   * Waits until no request is on its way. An answer says that the server is there, so one to a
   * question from before `goOffline()` would undo what the screen says without a connection.
   */
  async answered() {
    await waitFor(() => {
      if (asked > 0) throw new Error(`${String(asked)} requests without an answer`);
    });
  },
};

/**
 * Wraps `fetch` (after MSW has patched it) so requests fail while the network is offline, and a
 * `FormData` body goes as `multipart/form-data` (`multipart.ts`).
 */
export function installNetwork() {
  const answering = globalThis.fetch;
  const answer: typeof fetch = async (input, init) => {
    if (!(init?.body instanceof FormData)) return answering(input, init);
    const { body, contentType } = await encodeMultipart(init.body);
    const headers = new Headers(init.headers);
    headers.set('Content-Type', contentType);
    return answering(input, { ...init, headers, body });
  };
  globalThis.fetch = async (input, init) => {
    if (offline) throw new TypeError('Failed to fetch');
    asked++;
    try {
      return await answer(input, init);
    } finally {
      asked--;
    }
  };
}
