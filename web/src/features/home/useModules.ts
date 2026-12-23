import { useMemo } from 'react';
import { MODULES, type ModuleId } from './modules';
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

/**
 * Whether this Member has the Module on, for what it adds outside its own screens (frontend.md
 * "Trial Modules"); `undefined` until a pull has brought the Member's choices.
 */
export function useModuleOn(id: ModuleId): boolean | undefined {
  const { items, pulled } = useModules();
  return pulled ? items?.find((module) => module.id === id)?.shown : undefined;
}
