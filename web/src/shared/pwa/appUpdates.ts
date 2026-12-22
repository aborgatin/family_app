/*
 * A new version without a force-close (#126; frontend.md "PWA", Updates). iOS keeps an installed
 * app suspended instead of closing it, so coming back to it resumes the old page, and it seldom
 * checks for a new `sw.js` on its own. So: each time the app comes back to the foreground, ask the
 * service worker to check for an update; when a new worker takes control of this page, reload it
 * once, at a moment the Member can't be in the middle of something. A screen with nothing to lose
 * doesn't wait for that moment (`takeUpdate`, #232).
 */

import { reloadPage } from '@/shared/browser';

/** How long after coming back to the foreground a reload still counts as part of the return. */
export const RELOAD_WINDOW_MS = 10_000;

/** How long `takeUpdate` waits for a new version, the check for it included. */
export const UPDATE_WAIT_MS = 15_000;

/** The input events that mean the Member has started doing something on the page. */
const INPUT_EVENTS = ['pointerdown', 'keydown'] as const;

/** What `startAppUpdates` uses of the browser; tests pass fakes. */
export interface AppUpdateEnvironment {
  document: Pick<Document, 'visibilityState' | 'addEventListener' | 'removeEventListener'>;
  /** `navigator.serviceWorker`, or undefined where there is none. */
  serviceWorker:
    | Pick<
        ServiceWorkerContainer,
        'controller' | 'getRegistration' | 'addEventListener' | 'removeEventListener'
      >
    | undefined;
  reload: () => void;
  now: () => number;
}

/** How `takeUpdate` ends when it doesn't reload the page. */
export type NoUpdate =
  /** There is no new version, or the check can't run. */
  | 'none'
  /** The new version hasn't arrived in `UPDATE_WAIT_MS`. */
  | 'late';

/** `takeUpdate` of the running `startAppUpdates`; undefined while none runs. */
let running: typeof takeUpdate | undefined;

/**
 * The address `takeUpdate` last reloaded at, kept in the window's session storage, so the page
 * that loads there doesn't reload again. With storage blocked it isn't kept, and only a newer
 * version found there reloads again.
 */
const RELOADED_AT = 'family-app.reloaded-at';

function rememberReloadAt(address: string) {
  try {
    sessionStorage.setItem(RELOADED_AT, address);
  } catch {
    // Storage blocked.
  }
}

/** Whether `takeUpdate` has just reloaded the page at `address`; true once per reload. */
function wasReloadedAt(address: string): boolean {
  try {
    if (sessionStorage.getItem(RELOADED_AT) !== address) return false;
    sessionStorage.removeItem(RELOADED_AT);
    return true;
  } catch {
    return false;
  }
}

/**
 * For a screen with nothing to lose, at an address this version of the app doesn't know (#232):
 * asks for a new version now, and reloads the page as soon as its worker takes over, touched or
 * not, for as long as the screen is open; at once when one took over earlier. `onNoUpdate` says
 * when there is nothing to wait for any more. At an `address` it has just reloaded at there is no
 * second try: that is `'none'`. Returns the function to call when the screen closes.
 */
export function takeUpdate(address: string, onNoUpdate: (outcome: NoUpdate) => void): () => void {
  if (running) return running(address, onNoUpdate);
  onNoUpdate('none');
  return () => {};
}

function browserEnvironment(): AppUpdateEnvironment {
  return {
    document,
    serviceWorker: 'serviceWorker' in navigator ? navigator.serviceWorker : undefined,
    reload: reloadPage,
    now: () => Date.now(),
  };
}

/**
 * Starts watching for a new version; returns the function that stops. When a new worker takes
 * control, the page reloads at once if it came back to the foreground less than
 * `RELOAD_WINDOW_MS` ago (or just loaded) and nothing has been touched or typed since; otherwise
 * it reloads the next time it comes back to the foreground. A worker taking control of a page
 * that had none (the first install) is not a new version.
 */
export function startAppUpdates(env: AppUpdateEnvironment = browserEnvironment()): () => void {
  const { document: doc, serviceWorker } = env;
  if (!serviceWorker) return () => {};

  let hadController = serviceWorker.controller != null;
  let visibleSince: number | undefined = doc.visibilityState === 'visible' ? env.now() : undefined;
  let touched = false;
  let reloadPending = false;
  let reloaded = false;
  /** The address of the open screen that called `takeUpdate`: it reloads whenever it can. */
  let unknownAddress: string | undefined;

  const reload = () => {
    if (reloaded) return;
    reloaded = true;
    if (unknownAddress !== undefined) rememberReloadAt(unknownAddress);
    env.reload();
  };

  const checkForUpdate = () => {
    serviceWorker
      .getRegistration()
      .then((registration) => registration?.update())
      .catch(() => {
        // Offline or the check failed: the next return to the foreground tries again.
      });
  };

  const onVisibilityChange = () => {
    if (doc.visibilityState !== 'visible') {
      visibleSince = undefined;
      return;
    }
    if (reloadPending) {
      reload();
      return;
    }
    visibleSince = env.now();
    touched = false;
    checkForUpdate();
  };

  const onInput = () => {
    touched = true;
  };

  const onControllerChange = () => {
    if (!hadController) {
      hadController = true;
      return;
    }
    const justReturned =
      visibleSince !== undefined && env.now() - visibleSince <= RELOAD_WINDOW_MS && !touched;
    if (justReturned || unknownAddress !== undefined) reload();
    else reloadPending = true;
  };

  /** Whether the server has a new version, now being installed; false when the check can't run. */
  const findUpdate = async () => {
    // A page no worker controls came from the server: it is the newest version already.
    if (serviceWorker.controller == null) return false;
    const registration = await serviceWorker.getRegistration();
    if (!registration) return false;
    // Offline the check fails, but a new version may be installing already.
    await registration.update().catch(() => undefined);
    return registration.installing != null || registration.waiting != null;
  };

  const take: typeof takeUpdate = (address, onNoUpdate) => {
    unknownAddress = address;
    const close = () => {
      unknownAddress = undefined;
    };
    if (reloadPending) {
      reload();
      return close;
    }
    if (wasReloadedAt(address)) {
      onNoUpdate('none');
      return close;
    }
    let waiting = true;
    const end = (outcome: NoUpdate) => {
      if (waiting && !reloaded) onNoUpdate(outcome);
      waiting = false;
      clearTimeout(timer);
    };
    const timer = setTimeout(() => {
      end('late');
    }, UPDATE_WAIT_MS);
    void findUpdate()
      .catch(() => false)
      .then((found) => {
        if (!found) end('none');
      });
    return () => {
      waiting = false;
      clearTimeout(timer);
      close();
    };
  };
  running = take;

  doc.addEventListener('visibilitychange', onVisibilityChange);
  for (const type of INPUT_EVENTS) doc.addEventListener(type, onInput, { capture: true });
  serviceWorker.addEventListener('controllerchange', onControllerChange);

  return () => {
    if (running === take) running = undefined;
    doc.removeEventListener('visibilitychange', onVisibilityChange);
    for (const type of INPUT_EVENTS) doc.removeEventListener(type, onInput, { capture: true });
    serviceWorker.removeEventListener('controllerchange', onControllerChange);
  };
}
