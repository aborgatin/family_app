import { useEffect, useState } from 'react';
import { useServerReachable } from '@/shared/api';
import type { deviceValue } from '@/shared/deviceStorage';

/**
 * Whether the server has something the operator may turn on. `ask` asks it, again whenever it is
 * back; `stored` is what it said last, so that offline the screens show as they were.
 */
export function useServerOffer(
  stored: ReturnType<typeof deviceValue>,
  ask: () => Promise<boolean>,
): boolean {
  const reachable = useServerReachable();
  const [offered, setOffered] = useState(() => stored.read() === 'on');
  useEffect(() => {
    if (!reachable) return;
    let left = false;
    ask()
      .then((on) => {
        stored.write(on ? 'on' : null);
        if (!left) setOffered(on);
      })
      // As it was: without a connection nobody can say otherwise.
      .catch(() => undefined);
    return () => {
      left = true;
    };
  }, [reachable, stored, ask]);
  return offered;
}
