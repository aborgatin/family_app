import { useSyncExternalStore } from 'react';
import { deviceValue } from '@/shared/deviceStorage';

/**
 * «Отладка свайпов»: a switch on this device, and what `SwipeBack` made of the last touch, which
 * `SwipeDebugPanel` shows while it is on.
 */

/** What a touch is doing, or how it ended. */
export type SwipeVerdict =
  /** Not 10px away yet. */
  | 'still'
  /** A swipe; letting go does nothing yet. */
  | 'short'
  /** A swipe; letting go goes back or changes the tab. */
  | 'far'
  /** Not far, but letting go this quickly is enough. */
  | 'flick'
  | 'wentBack'
  | 'changedTab'
  | 'tooShort'
  /** No tab on that side. */
  | 'noTab'
  | 'edge'
  | 'steep'
  | 'leftOnly'
  | 'browser'
  | 'secondFinger'
  | 'noBackButton'
  | 'busy'
  | 'ownSwipes'
  | 'rowOpen';

export interface SwipeReport {
  startX: number;
  startY: number;
  startedAt: number;
  /** From where it began: to the right is positive (px). */
  dx: number;
  dy: number;
  /** The furthest it was to the right and to the left (px, both positive). */
  furthestRight: number;
  furthestLeft: number;
  ms: number;
  verdict: SwipeVerdict;
  /** For `short`, `far` and `tooShort`: px left until that changes. */
  left?: number | undefined;
}

const listeners = new Set<() => void>();
function subscribe(listener: () => void) {
  listeners.add(listener);
  return () => {
    listeners.delete(listener);
  };
}
function changed() {
  for (const listener of listeners) listener();
}

const stored = deviceValue('family-app.swipe-debug');
let on = stored.read() === 'on';
let report: SwipeReport | undefined;

/** Whether «Отладка свайпов» is on, and the switch for it. */
export function useSwipeDebug() {
  return {
    on: useSyncExternalStore(subscribe, () => on),
    setOn: (value: boolean) => {
      on = value;
      report = undefined;
      stored.write(value ? 'on' : null);
      changed();
    },
  };
}

export function useSwipeReport(): SwipeReport | undefined {
  return useSyncExternalStore(subscribe, () => report);
}

/** A finger went down. */
export function reportTouch(event: PointerEvent, verdict: SwipeVerdict) {
  if (!on) return;
  report = {
    startX: event.clientX,
    startY: event.clientY,
    startedAt: Date.now(),
    dx: 0,
    dy: 0,
    furthestRight: 0,
    furthestLeft: 0,
    ms: 0,
    verdict,
  };
  changed();
}

/** The finger moved. */
export function reportMove(event: PointerEvent) {
  if (!on || report === undefined) return;
  const dx = event.clientX - report.startX;
  report = {
    ...report,
    dx,
    dy: event.clientY - report.startY,
    furthestRight: Math.max(report.furthestRight, dx),
    furthestLeft: Math.max(report.furthestLeft, -dx),
    ms: Date.now() - report.startedAt,
  };
  changed();
}

export function reportVerdict(verdict: SwipeVerdict, left?: number) {
  if (!on || report === undefined) return;
  report = { ...report, verdict, left };
  changed();
}
