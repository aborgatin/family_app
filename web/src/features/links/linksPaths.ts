import { generatePath } from 'react-router';

/** «Ссылки»: the Folders and the search, from its tile on Home. */
export const LINKS_PATH = '/links';

/** The route of a Folder's screen. */
export const FOLDER_PATH = '/links/folders/:folderId';

/** The route of «Настройки папки», from the Folder's «⋯». */
export const FOLDER_SETTINGS_PATH = '/links/folders/:folderId/settings';

/** The route of a Link's own screen. */
export const LINK_PATH = '/links/:linkId';

/** The route of a Link's reading screen: its Kept page whole. */
export const LINK_READING_PATH = '/links/:linkId/read';

/** The query parameter of `LINKS_PATH` with the search's text. */
export const SEARCH_PARAM = 'q';

export function folderPath(folderId: string): string {
  return generatePath(FOLDER_PATH, { folderId });
}

export function folderSettingsPath(folderId: string): string {
  return generatePath(FOLDER_SETTINGS_PATH, { folderId });
}

export function linkPath(linkId: string): string {
  return generatePath(LINK_PATH, { linkId });
}

export function linkReadingPath(linkId: string): string {
  return generatePath(LINK_READING_PATH, { linkId });
}

/** «Ссылки» showing what `text` finds. */
export function searchPath(text: string): string {
  return `${LINKS_PATH}?${new URLSearchParams({ [SEARCH_PARAM]: text }).toString()}`;
}

/**
 * Settings «Команда «В Семью»», the Shortcut keys (#266); under `/settings`, whose feature imports
 * this one, so the prefix is written out here.
 */
export const SHORTCUT_SETTINGS_PATH = '/settings/shortcut';

/** Settings «Видео на устройстве», the Device copies (#297); written out for the same reason. */
export const DEVICE_VIDEOS_PATH = '/settings/videos';
