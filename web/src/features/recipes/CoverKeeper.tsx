import { useEffect, useRef } from 'react';
import { keepCovers } from './keepCovers';
import { useCoverIds } from './useRecipes';

/**
 * Keeps every Recipe's cover on this device while `on` and a Member is logged in, whatever screen is
 * open (`keepCovers`); turned off, it fetches nothing more and leaves what is kept. Shows nothing;
 * mount it once, for the whole app.
 */
export function CoverKeeper({ on }: { on: boolean }) {
  const coverIds = useCoverIds();
  const keeper = useRef<ReturnType<typeof keepCovers>>(undefined);
  useEffect(() => {
    if (!on) return;
    const started = keepCovers();
    keeper.current = started;
    return () => {
      started.stop();
      keeper.current = undefined;
    };
  }, [on]);
  useEffect(() => {
    if (coverIds !== undefined) keeper.current?.want(coverIds);
  }, [coverIds, on]);
  return null;
}
