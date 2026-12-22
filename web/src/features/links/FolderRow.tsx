import { useTranslation } from 'react-i18next';
import { IconSquare, ListRow } from '@/shared/ui';
import { FOLDER_VISIBILITIES, folderIcon } from './folderIcon';
import { folderPath } from './linksPaths';
import type { Folder } from './useFolders';

interface FolderRowProps {
  folder: Folder;
  /** How many Links it holds; `undefined` while they are read. */
  count: number | undefined;
}

/**
 * A row opening a Folder: its icon with the Visibility badge (read by VoiceOver after the name,
 * «Личная» / «Общая»), its name and how many Links it holds.
 */
export function FolderRow({ folder, count }: FolderRowProps) {
  const { t } = useTranslation();
  const visibility = FOLDER_VISIBILITIES.find(({ value }) => value === folder.visibility);
  return (
    <ListRow
      to={folderPath(folder.id)}
      title={folder.name}
      spokenText={visibility === undefined ? undefined : t(visibility.label)}
      leading={<IconSquare {...folderIcon(folder)} badge={visibility?.badge} />}
      value={count}
    />
  );
}
