import { useEffect, useRef } from 'react';
import { keepCovers } from './keepCovers';
import { useCoverIds } from './useRecipes';

/**
 * Keeps every Recipe's cover on this device while a Member is logged in, whatever screen is open
 * (`keepCovers`). Shows nothing; mount it once, for the whole app.
 */
export function CoverKeeper() {
  const coverIds = useCoverIds();
  const keeper = useRef<ReturnType<typeof keepCovers>>(undefined);
  useEffect(() => {
    const started = keepCovers();
    keeper.current = started;
    return () => {
      started.stop();
    };
  }, []);
  useEffect(() => {
    if (coverIds !== undefined) keeper.current?.want(coverIds);
  }, [coverIds]);
  return null;
}
