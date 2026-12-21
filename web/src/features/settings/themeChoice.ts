import { deviceValue } from '@/shared/deviceStorage';

/** This device's theme: follow the system («Авто»), or always light / dark. */
export type ThemeChoice = 'auto' | 'light' | 'dark';

/** The `localStorage` key the theme script in index.html reads (docs/design.md "Theme"). */
const KEY = 'theme';
const stored = deviceValue(KEY);

export function readThemeChoice(): ThemeChoice {
  const choice = stored.read();
  return choice === 'light' || choice === 'dark' ? choice : 'auto';
}

/**
 * Stores the choice and tells the theme script to apply it in this window now. Storage blocked:
 * the theme script can't see the choice, so the theme stays as it is.
 */
export function storeThemeChoice(choice: ThemeChoice) {
  stored.write(choice === 'auto' ? null : choice);
  window.dispatchEvent(new StorageEvent('storage', { key: KEY }));
}
