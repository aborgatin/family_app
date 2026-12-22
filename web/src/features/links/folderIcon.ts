import {
  iconColor,
  iconPicture,
  type IconBadge,
  type IconPicture,
  type IconValue,
} from '@/shared/ui';
import type { Folder } from './useFolders';

/** A Folder's icon until one is chosen for it. */
export const DEFAULT_FOLDER_ICON: IconValue<IconPicture> = { icon: 'bookmark', color: 'indigo' };

/** The icon a Folder is shown with: its own picture and colour, each the default while it has none. */
export function folderIcon(folder: Pick<Folder, 'icon' | 'iconColor'>): IconValue<IconPicture> {
  return {
    icon: iconPicture(folder.icon) ?? DEFAULT_FOLDER_ICON.icon,
    color: iconColor(folder.iconColor) ?? DEFAULT_FOLDER_ICON.color,
  };
}

/** Each Visibility: the badge on the Folder's icon and its i18n key, in the order of the choice. */
export const FOLDER_VISIBILITIES = [
  { value: 'PRIVATE', badge: 'private', label: 'links.folder.visibility.private' },
  { value: 'SHARED', badge: 'shared', label: 'links.folder.visibility.shared' },
] as const satisfies readonly { value: Folder['visibility']; badge: IconBadge; label: string }[];
