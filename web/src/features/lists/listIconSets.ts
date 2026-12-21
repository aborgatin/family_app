import { useTranslation } from 'react-i18next';
import { knownCode } from '@/shared/codes';
import { ICON_COLORS, type IconColor, type IconName } from '@/shared/ui';

/**
 * The pictures a List icon is chosen from (spec #13 "Icon set", ticket #212), in picker order: a
 * code is its `Icon` name. The backend's `ListIcons` holds the same codes and rejects any other
 * (`list.icon_invalid`); each has a name in `ru.json` › `lists.icon.pictures`.
 */
export const LIST_ICON_PICTURES = [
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

export type ListIconPicture = (typeof LIST_ICON_PICTURES)[number];

/** The picture for a code, `undefined` for none or one this build doesn't know. */
export function listIconPicture(code: string | null | undefined): ListIconPicture | undefined {
  return knownCode(LIST_ICON_PICTURES, code);
}

/** The icon colour for a code (`ICON_COLORS`), `undefined` for none or an unknown one. */
export function listIconColor(code: string | null | undefined): IconColor | undefined {
  return knownCode(ICON_COLORS, code);
}

/** The pictures with their names, in picker order, for IconChoice. */
export function useListIconPictures(): { value: ListIconPicture; label: string }[] {
  const { t } = useTranslation();
  return LIST_ICON_PICTURES.map((value) => ({ value, label: t(`lists.icon.pictures.${value}`) }));
}
