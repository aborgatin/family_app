import { useMemo } from 'react';
import { MODULES } from './modules';
import { useHomeChoices } from './useHomeChoices';

/**
 * The Modules as this Member chose them (Module choices, GLOSSARY), and every change to them
 * (`useHomeChoices`). A Module's choice is stored under its id; without one it shows, unless it is
 * a trial.
 */
export function useModules() {
  // Read on each render, not once: the tests put Modules of their own in its place.
  const catalog = MODULES;
  return useHomeChoices(
    useMemo(
      () =>
        catalog.map((module) => ({
          ...module,
          code: module.id,
          shownByDefault: module.state !== 'trial',
        })),
      [catalog],
    ),
  );
}
