/** Route of the Child page, opened from a tile of «Дети» on Home. */
export const CHILD_PATH = '/children/:id';

/** Path of the Child page of the Child with this id. */
export function childPath(id: string): string {
  return CHILD_PATH.replace(':id', encodeURIComponent(id));
}

/** Route of a Child's settings screen, opened from «Дети» in Settings. */
export const CHILD_SETTINGS_PATH = '/settings/children/:id';

/** Path of the settings screen of the Child with this id. */
export function childSettingsPath(id: string): string {
  return CHILD_SETTINGS_PATH.replace(':id', encodeURIComponent(id));
}
