import './yearsAhead';
import 'fake-indexeddb/auto';
import '@testing-library/jest-dom/vitest';
import { cleanup, configure } from '@testing-library/react';
import { afterAll, afterEach, beforeAll, beforeEach } from 'vitest';
import { reportServerReachable } from '@/shared/api/serverReachable';
import { stopSync } from '@/shared/sync/engine';
import { dismissSaveRejection } from '@/shared/sync/saveRejection';
import { localStore } from '@/shared/sync/localStore';
import { fakeCaches, installCacheStorage } from './cacheStorage';
import { FakeEventSource } from './eventSource';
import { installNearWindow } from './nearWindow';
import { installNetwork, network } from './network';
import { installPointerCapture, resetPointerCapture } from './pointerCapture';
import { server } from './server';
import { syncServer } from './syncServer';
import { failOnUnhandledRequests, watchUnhandledRequests } from './unhandledRequests';

// fake-indexeddb gives jsdom an IndexedDB, so the real Dexie local store runs in tests.

// `findBy` and `waitFor` give up after 1 s by default. On a loaded computer a file's first render
// with its first pull takes longer, which failed tests whose screen was still on its way.
configure({ asyncUtilTimeout: 3000 });

// Any request without a handler is refused, so no test silently hits the network, and fails the test
// that made it (`failOnUnhandledRequests` below): the app takes a refusal for a lost connection.
beforeAll(() => {
  server.listen({ onUnhandledFrame: 'error' });
  watchUnhandledRequests();
  // After MSW has patched fetch: `network.goOffline()` fails every request (network.ts).
  installNetwork();
});
// jsdom lays nothing out, so it has no scrolling and nothing resizes.
Element.prototype.scrollIntoView = () => undefined;
installPointerCapture();
globalThis.ResizeObserver = class {
  observe() {}
  unobserve() {}
  disconnect() {}
};

beforeEach(() => {
  globalThis.EventSource = FakeEventSource as unknown as typeof EventSource;
  // jsdom has no Cache Storage: every test gets an empty one.
  installCacheStorage();
  installNearWindow();
});
afterEach(async () => {
  cleanup();
  // Unmounting stops the engine; make sure, then empty the local store for the next test.
  stopSync();
  await localStore.transaction('rw', localStore.tables, () =>
    Promise.all(localStore.tables.map((table) => table.clear())),
  );
  // Device state outside the store too (a pending logout, the theme).
  localStorage.clear();
  sessionStorage.clear();
  server.resetHandlers();
  syncServer.reset();
  network.goOnline();
  FakeEventSource.reset();
  fakeCaches.reset();
  resetPointerCapture();
  // Reachability is module state: a test that ended offline must not leave the next one offline.
  reportServerReachable(true);
  // So is the rejection on show: a test whose push was rejected must not show it in the next one.
  dismissSaveRejection();
  // Last, so that the next test starts clean also after a test that fails here.
  await failOnUnhandledRequests();
});
afterAll(async () => {
  // One that the last test left on its way.
  await failOnUnhandledRequests();
  server.close();
});
