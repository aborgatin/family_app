import { useEffect, useMemo, useRef } from 'react';
import { useRows } from '@/shared/sync';
import { keepCovers } from './keepCovers';
import type { Recipe } from './useRecipes';

/**
 * Keeps every Recipe's cover on this device while a Member is logged in, whatever screen is open
 * (`keepCovers`). Shows nothing; mount it once, for the whole app.
 */
export function CoverKeeper() {
  const recipes = useRows('recipe') as unknown as Recipe[] | undefined;
  // One text, so a change to anything else of a Recipe changes nothing here.
  const named = useMemo(
    () =>
      recipes
        ?.flatMap(({ coverId }) => coverId ?? [])
        .sort()
        .join(' '),
    [recipes],
  );
  const keeper = useRef<ReturnType<typeof keepCovers>>(undefined);
  useEffect(() => {
    const started = keepCovers();
    keeper.current = started;
    return () => {
      started.stop();
    };
  }, []);
  useEffect(() => {
    if (named !== undefined) keeper.current?.want(named === '' ? [] : named.split(' '));
  }, [named]);
  return null;
}
