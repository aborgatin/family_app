import { useCallback, useState } from 'react';
import { useTranslation } from 'react-i18next';
import { useNavigate, useParams } from 'react-router';
import { useSession } from '@/features/auth';
import type { Visibility } from '@/features/lists';
import {
  autoSaveMessages,
  ConfirmRow,
  GroupedSection,
  IconChoice,
  IconSquare,
  InputRow,
  ListRow,
  Page,
  Sections,
  SegmentedControl,
  useAutoSaveChoice,
  useAutoSaveText,
} from '@/shared/ui';
import { FOLDER_VISIBILITIES, folderIcon } from './folderIcon';
import { LinksMissing } from './LinksMissing';
import { folderPath, LINKS_PATH } from './linksPaths';
import { folderOf, type Folder } from './useFolders';
import { useLinks, type Links } from './useLinks';

/**
 * «Настройки папки» (`/links/folders/:folderId/settings`), back to the Folder: «Название» and
 * «Иконка» for any Member who sees it, Visibility («Личная» / «Общая») and «Удалить папку» only for
 * its Owner (the server enforces both). Deleting asks first, naming how many Links go with it, then
 * goes to «Ссылки». Data only through `useLinks()`.
 */
export function FolderSettingsPage() {
  const { t } = useTranslation();
  const { folderId } = useParams();
  const memberId = useSession().session.member?.id;
  const links = useLinks();
  const folder = folderOf(links.folders.load, folderId);
  if (folder === undefined || links.load.status === 'loading') {
    return (
      <LinksMissing loading={links.load.status === 'loading'} text={t('links.folder.notFound')} />
    );
  }

  const owned = folder.ownerId === memberId;
  const count = links.load.value.filter((link) => link.folderId === folder.id).length;
  return (
    <Page
      title={t('links.folder.settings')}
      back={{ to: folderPath(folder.id), title: folder.name }}
    >
      <Sections>
        <FolderDetailsSection
          key={folder.id}
          folder={folder}
          owned={owned}
          change={links.folders.change}
        />
        {owned && <DeleteFolder folder={folder} count={count} remove={links.folders.remove} />}
      </Sections>
    </Page>
  );
}

interface FolderDetailsSectionProps {
  folder: Folder;
  /** Whether the Member is the Folder's Owner, who alone may change its Visibility. */
  owned: boolean;
  change: Links['folders']['change'];
}

/** «Название», «Иконка» and the Owner's Visibility, each saved on its own. */
function FolderDetailsSection({ folder, owned, change }: FolderDetailsSectionProps) {
  const { t } = useTranslation();
  const { id } = folder;
  const [choosing, setChoosing] = useState(false);
  const icon = folderIcon(folder);
  const name = useAutoSaveText({
    name: 'name',
    saved: folder.name,
    save: useCallback(
      async (value: string) => {
        await change(id, { name: value.trim() });
        return value.trim();
      },
      [id, change],
    ),
    required: true,
  });
  const visibility = useAutoSaveChoice<Visibility>({
    name: 'visibility',
    saved: folder.visibility,
    save: useCallback(
      async (value: Visibility) => {
        await change(id, { visibility: value });
        return value;
      },
      [id, change],
    ),
  });

  return (
    <GroupedSection messages={autoSaveMessages([name.failure, visibility.failure])}>
      <InputRow label={t('links.folder.name')} autoComplete="off" {...name.input} />
      <ListRow
        title={t('links.folder.icon')}
        value={<IconSquare {...icon} />}
        onClick={() => {
          setChoosing(true);
        }}
      />
      {owned && (
        <SegmentedControl
          label={t('links.folder.visibility.label')}
          options={FOLDER_VISIBILITIES.map(({ value, label }) => ({ value, label: t(label) }))}
          {...visibility.control}
        />
      )}
      <IconChoice
        open={choosing}
        onOpenChange={setChoosing}
        value={icon}
        onChange={(pick) => {
          // Only what was picked: the other stays the default while never chosen.
          void change(
            id,
            pick.icon === undefined ? { iconColor: pick.color } : { icon: pick.icon },
          );
        }}
      />
    </GroupedSection>
  );
}

interface DeleteFolderProps {
  folder: Folder;
  /** How many Links go with it. */
  count: number;
  remove: Links['folders']['remove'];
}

/** «Удалить папку»: asks «Удалить папку „…“ и 3 ссылки в ней?», goes to «Ссылки» and deletes. */
function DeleteFolder({ folder, count, remove }: DeleteFolderProps) {
  const { t } = useTranslation();
  const navigate = useNavigate();
  const { name } = folder;
  return (
    <GroupedSection>
      <ConfirmRow
        title={t('links.folder.delete')}
        confirm={{
          title:
            count === 0
              ? t('links.folder.confirmDeleteEmpty', { name })
              : t('links.folder.confirmDelete', { name, count }),
          action: t('ui.delete'),
        }}
        onConfirm={() => {
          // Leave first: the Folder is gone from the local store as soon as it is deleted.
          void navigate(LINKS_PATH, { replace: true });
          void remove(folder.id);
        }}
      />
    </GroupedSection>
  );
}
