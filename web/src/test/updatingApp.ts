import { vi } from 'vitest';
import { startAppUpdates, type AppUpdateEnvironment } from '@/shared/pwa';

/** What `registration.update()` finds: nothing new, a new version it starts to install, or no answer. */
type Check = 'nothing' | 'newVersion' | 'offline' | 'hangs';

/**
 * The installed app watching for a new version, as `main.tsx` starts it, on a fake service worker
 * (jsdom has none): start it before `renderApp`. `check` is what a check for an update finds,
 * `controlled: false` a page no worker controls, `registered: false` a device with no registration,
 * `outdated: true` a page whose worker was replaced while it loaded, before anything watched.
 */
export function updatingApp({
  check = 'nothing',
  controlled = true,
  registered = true,
  outdated = false,
}: { check?: Check; controlled?: boolean; registered?: boolean; outdated?: boolean } = {}) {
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
  const page = Object.assign(new EventTarget(), { visibilityState: 'visible' });
  const reload = vi.fn();
  const stop = startAppUpdates({
    document: page,
    serviceWorker: container,
    reload,
    now: () => Date.now(),
    isOutdated: () => Promise.resolve(outdated),
  } as unknown as AppUpdateEnvironment);

  return {
    /** Reloads of the page so far (the page itself stays: jsdom can't reload). */
    reload,
    /** Checks for an update so far. */
    update: registration.update,
    stop,
    /** The Member touches the page. */
    touch: () => page.dispatchEvent(new Event('pointerdown')),
    /** The new worker takes control of the page. */
    newWorkerTakesOver: () => {
      registration.installing = null;
      container.controller = {};
      container.dispatchEvent(new Event('controllerchange'));
    },
  };
}
