import { expect } from 'vitest';
import { server } from './server';

/*
 * A request no MSW handler answers fails the test that made it. MSW refuses such a request, but the
 * app takes that for a lost connection, so the test would pass. `setup.ts` watches every test:
 *
 *   watchUnhandledRequests();            // once a file, after `server.listen()`
 *   await failOnUnhandledRequests();     // after each test
 */

/** The test that was running when a request started, by the request's id. */
const askedIn = new Map<string, string>();
let unhandled: string[] = [];

export function watchUnhandledRequests() {
  server.events.on('request:start', ({ requestId }) => {
    askedIn.set(requestId, expect.getState().currentTestName ?? 'no test');
  });
  server.events.on('request:end', ({ requestId }) => {
    askedIn.delete(requestId);
  });
  server.events.on('request:unhandled', ({ requestId, request }) => {
    const { pathname, search } = new URL(request.url);
    unhandled.push(
      `${request.method} ${pathname}${search} (in "${askedIn.get(requestId) ?? 'no test'}")`,
    );
  });
}

/** The requests without a handler so far, forgotten once taken. */
export function takeUnhandledRequests(): string[] {
  const taken = unhandled;
  unhandled = [];
  return taken;
}

/** Throws when a request had no handler, also one the test did not wait for. */
export async function failOnUnhandledRequests() {
  // MSW looks for a handler asynchronously: let it finish with a request made at the test's end.
  await new Promise((resolve) => setTimeout(resolve));
  const requests = takeUnhandledRequests();
  if (requests.length === 0) return;
  throw new Error(
    `No handler for:\n${requests.map((request) => `  ${request}`).join('\n')}\n` +
      'Add one with server.use(...), or a fixture of src/test that has it.',
  );
}
