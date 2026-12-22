import { useTranslation } from 'react-i18next';
import { knownCode } from '@/shared/codes';
import type { IconName } from './Icon';
import { ICON_COLORS, type IconColor } from './IconSquare';

/**
 * The pictures the icon of a List or a Folder is chosen from (spec #13 "Icon set", ticket #212;
 * #262), in picker order: a code is its `Icon` name. The backend's `IconSet` holds the same codes
 * and rejects any other (`list.icon_invalid`, `folder.icon_invalid`); each has a name in `ru.json`
 * › `ui.iconPictures`.
 */
export const ICON_PICTURES = [
  'cart',
  'pill',
  'mountain',
  'gift',
  'listChecks',
  'book',
  'bookmark',
  'dice',
  'home',
  'baby',
  'car',
  'plane',
  'luggage',
  'tree',
  'tools',
  'paw',
  'heart',
  'star',
  'music',
  'sport',
  'clothes',
  'flower',
  'coffee',
  'cake',
  'toy',
  'money',
  'work',
  'study',
  'calendar',
  'lightbulb',
] as const satisfies readonly IconName[];

export type IconPicture = (typeof ICON_PICTURES)[number];

/** The picture for a code, `undefined` for none or one this build doesn't know. */
export function iconPicture(code: string | null | undefined): IconPicture | undefined {
  return knownCode(ICON_PICTURES, code);
}

/** The icon colour for a code (`ICON_COLORS`), `undefined` for none or an unknown one. */
export function iconColor(code: string | null | undefined): IconColor | undefined {
  return knownCode(ICON_COLORS, code);
}

/** The pictures with their names, in picker order, for IconChoice. */
export function useIconPictures(): { value: IconPicture; label: string }[] {
  const { t } = useTranslation();
  return ICON_PICTURES.map((value) => ({ value, label: t(`ui.iconPictures.${value}`) }));
}
