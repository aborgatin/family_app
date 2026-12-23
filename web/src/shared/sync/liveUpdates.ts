import { subscribeServerReachable } from '@/shared/api';
import { backoff } from '@/shared/retry';
import { storedVersion } from './localStore';

/*
 * Live updates (spec #3 "Live updates: SSE"): an `EventSource` on the server's stream. Its only
 * event, `changed`, carries the server's latest Version (never data); when that is above the
 * stored one, the engine is asked to sync, and the pull brings the change. The server sends one on
 * connect too, so a reconnect catches up on what was missed.
 *
 * The browser reconnects by itself after most drops. When it gives up (an error answer, e.g. the
 * server is down or the session ended), this reopens the stream with backoff (1 s doubling to
 * 30 s), and at once when the network or the server is back or the app returns to the foreground.
 */

export const LIVE_UPDATES_URL = '/api/sync/events';

/** Opens the stream, calling `onNewerVersion` when the server is ahead; returns the close. */
export function openLiveUpdates(onNewerVersion: () => void): () => void {
  let source: EventSource | undefined;
  let closed = false;
  const retry = backoff(1000, 30_000);

  const onChanged = (event: MessageEvent<string>) => {
    const version = versionOf(event.data);
    if (version === undefined) return;
    void storedVersion().then((stored) => {
      if (!closed && version > stored) onNewerVersion();
    });
  };

  const connect = () => {
    retry.cancel();
    source?.close();
    const current = new EventSource(LIVE_UPDATES_URL);
    source = current;
    current.addEventListener('changed', onChanged);
    current.addEventListener('open', () => {
      retry.worked();
    });
    current.addEventListener('error', () => {
      if (current === source && current.readyState === EventSource.CLOSED) retry.failed(connect);
    });
  };

  /** The network, the server or the app is back: reopen a stream the browser gave up on. */
  const reconnectIfGivenUp = () => {
    if (!closed && source?.readyState === EventSource.CLOSED) connect();
  };
  const onVisibilityChange = () => {
    if (document.visibilityState === 'visible') reconnectIfGivenUp();
  };

  connect();
  window.addEventListener('online', reconnectIfGivenUp);
  document.addEventListener('visibilitychange', onVisibilityChange);
  const stopReachable = subscribeServerReachable((reachable) => {
    if (reachable) reconnectIfGivenUp();
  });

  return () => {
    closed = true;
    retry.cancel();
    source?.close();
    window.removeEventListener('online', reconnectIfGivenUp);
    document.removeEventListener('visibilitychange', onVisibilityChange);
    stopReachable();
  };
}

function versionOf(data: string): number | undefined {
  try {
    const { version } = JSON.parse(data) as { version?: unknown };
    return typeof version === 'number' ? version : undefined;
  } catch {
    return undefined;
  }
}
