import { vi } from 'vitest';
import { startAppUpdates, type AppUpdateEnvironment } from '@/shared/pwa';

/** What `registration.update()` finds: nothing new, a new version it starts to install, or no answer. */
type Check = 'nothing' | 'newVersion' | 'offline' | 'hangs';

interface FakePageOptions {
  check?: Check;
  controlled?: boolean;
  registered?: boolean;
  outdated?: boolean;
}

/**
 * A fake page for `startAppUpdates`: a document whose visibility the test sets, and a service worker
 * container (jsdom has none). `check` is what a check for an update finds, `controlled: false` a
 * page no worker controls, `registered: false` a device with no registration, `outdated: true` a
 * page whose worker was replaced while it loaded, before anything watched.
 */
export function fakePage({
  check = 'nothing',
  controlled = true,
  registered = true,
  outdated = false,
}: FakePageOptions = {}) {
  const registration = {
    installing: null as object | null,
    waiting: null as object | null,
    update: vi.fn(() => {
      if (check === 'offline') return Promise.reject(new TypeError('Failed to update'));
      if (check === 'hangs') return new Promise<void>(() => {});
      if (check === 'newVersion') registration.installing = {};
      return Promise.resolve();
    }),
  };
  const container = Object.assign(new EventTarget(), {
    controller: controlled ? {} : null,
    getRegistration: () => Promise.resolve(registered ? registration : undefined),
  });
  const doc = Object.assign(new EventTarget(), {
    visibilityState: 'visible',
  });
  const showAs = (visibility: DocumentVisibilityState) => {
    doc.visibilityState = visibility;
    doc.dispatchEvent(new Event('visibilitychange'));
  };
  let waited = 0;
  const reload = vi.fn();

  return {
    env: {
      document: doc,
      serviceWorker: container,
      reload,
      now: () => Date.now() + waited,
      isOutdated: () => Promise.resolve(outdated),
    } as unknown as AppUpdateEnvironment,
    /** Reloads of the page so far (the page itself stays: jsdom can't reload). */
    reload,
    /** Checks for an update so far. */
    update: registration.update,
    /** Moves the page's clock on, without running timers. */
    wait: (ms: number) => {
      waited += ms;
    },
    hide: () => {
      showAs('hidden');
    },
    show: () => {
      showAs('visible');
    },
    /** The Member touches the page. */
    touch: () => doc.dispatchEvent(new Event('pointerdown')),
    /** The Member types. */
    type: () => doc.dispatchEvent(new Event('keydown')),
    /** The new worker takes control of the page. */
    newWorkerTakesOver: () => {
      registration.installing = null;
      container.controller = {};
      container.dispatchEvent(new Event('controllerchange'));
    },
  };
}

/**
 * The installed app watching for a new version on a `fakePage`, as `main.tsx` starts it: call it
 * before `renderApp`, and `stop()` after the test.
 */
export function updatingApp(options?: FakePageOptions) {
  const page = fakePage(options);
  return { ...page, stop: startAppUpdates(page.env) };
}
