/*
 * A new version without a force-close (#126; frontend.md "PWA", Updates). iOS keeps an installed
 * app suspended instead of closing it, so coming back to it resumes the old page, and it seldom
 * checks for a new `sw.js` on its own. So: each time the app comes back to the foreground, ask the
 * service worker to check for an update; when a new worker takes control of this page, reload it
 * once, at a moment the Member can't be in the middle of something. A screen with nothing to lose
 * doesn't wait for that moment (`takeUpdate`, #232); neither reloads while something would be lost
 * (`holdUpdate`, #285).
 */

import { reloadPage } from '@/shared/browser';
import { windowValue } from '@/shared/deviceStorage';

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
  /** Whether the page runs older code than the worker controlling it now serves. */
  isOutdated: () => Promise<boolean>;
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
const reloadedAt = windowValue('family-app.reloaded-at');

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

/** The `holdUpdate`s not released yet. */
const holds = new Set<symbol>();
/** Tells the running `startAppUpdates` that a hold is gone. */
let onReleased: (() => void) | undefined;

/**
 * Keeps an update from reloading the page until the returned function is called: a reload now would
 * lose something the Member did that isn't in the local store yet (a delete that can still be
 * undone). The reload then comes at the next moment it may. The Member's own reload isn't held.
 */
export function holdUpdate(): () => void {
  const hold = Symbol('update hold');
  holds.add(hold);
  return () => {
    holds.delete(hold);
    onReleased?.();
  };
}

function browserEnvironment(): AppUpdateEnvironment {
  return {
    document,
    serviceWorker: 'serviceWorker' in navigator ? navigator.serviceWorker : undefined,
    reload: reloadPage,
    now: () => Date.now(),
    isOutdated,
  };
}

/** Compares this page's script with the one in the `index.html` the worker has precached. */
async function isOutdated(): Promise<boolean> {
  const script = document.querySelector('script[type="module"][src]')?.getAttribute('src');
  if (script == null) return false;
  const answer = await fetch('/index.html');
  return answer.ok && !(await answer.text()).includes(`"${script}"`);
}

/**
 * Starts watching for a new version; returns the function that stops. When a new worker takes
 * control, the page reloads at once if it came back to the foreground less than
 * `RELOAD_WINDOW_MS` ago (or just loaded) and nothing has been touched or typed since; otherwise
 * it reloads the next time it comes back to the foreground. While a `holdUpdate` lasts it doesn't
 * reload; at its end it does if it still may, else on the next return. A worker taking control of a page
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
  /**
   * While a screen that called `takeUpdate` is open: it may reload at any moment. `keep` is the
   * address its reload keeps in `reloadedAt`, if any.
   */
  let takingUpdate: { keep: string | undefined } | undefined;

  const reload = () => {
    if (reloaded) return;
    if (holds.size > 0) {
      reloadPending = true;
      return;
    }
    reloaded = true;
    if (takingUpdate?.keep !== undefined) reloadedAt.write(takingUpdate.keep);
    env.reload();
  };

  const mayReloadNow = () => {
    const justReturned =
      visibleSince !== undefined && env.now() - visibleSince <= RELOAD_WINDOW_MS && !touched;
    return justReturned || takingUpdate !== undefined;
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
    visibleSince = env.now();
    touched = false;
    if (reloadPending) reload();
    else checkForUpdate();
  };

  const onInput = () => {
    touched = true;
  };

  const onControllerChange = () => {
    if (!hadController) {
      hadController = true;
      return;
    }
    if (mayReloadNow()) reload();
    else reloadPending = true;
  };

  const release = () => {
    if (reloadPending && mayReloadNow()) reload();
  };

  /**
   * Whether there is a new version: `installing`, or `ready` when its worker took over while this
   * page was loading, before its `controllerchange` could be heard. `none` too when the check
   * can't run.
   */
  const findUpdate = async (): Promise<'none' | 'installing' | 'ready'> => {
    // A page no worker controls came from the server: it is the newest version already.
    if (serviceWorker.controller == null) return 'none';
    const registration = await serviceWorker.getRegistration();
    if (!registration) return 'none';
    // Offline the check fails, but a new version may be installing already.
    await registration.update().catch(() => undefined);
    if (registration.installing != null || registration.waiting != null) return 'installing';
    return (await env.isOutdated()) ? 'ready' : 'none';
  };

  const take: typeof takeUpdate = (address, onNoUpdate) => {
    // For a pending reload it isn't kept: this version hasn't been checked for a newer one yet.
    takingUpdate = { keep: reloadPending ? undefined : address };
    const close = () => {
      takingUpdate = undefined;
    };
    if (reloadPending) {
      reload();
      return close;
    }
    if (reloadedAt.read() === address) {
      reloadedAt.write(null);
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
      .catch(() => 'none' as const)
      .then((found) => {
        if (found === 'none') end('none');
        else if (found === 'ready' && waiting) reload();
      });
    return () => {
      waiting = false;
      clearTimeout(timer);
      close();
    };
  };
  running = take;
  onReleased = release;

  doc.addEventListener('visibilitychange', onVisibilityChange);
  for (const type of INPUT_EVENTS) doc.addEventListener(type, onInput, { capture: true });
  serviceWorker.addEventListener('controllerchange', onControllerChange);

  return () => {
    if (running === take) running = undefined;
    if (onReleased === release) onReleased = undefined;
    doc.removeEventListener('visibilitychange', onVisibilityChange);
    for (const type of INPUT_EVENTS) doc.removeEventListener(type, onInput, { capture: true });
    serviceWorker.removeEventListener('controllerchange', onControllerChange);
  };
}
