import { useTranslation } from 'react-i18next';
import { useParams } from 'react-router';
import { Button, EmptyState, GroupedSection, NavMenu, Page, Sections } from '@/shared/ui';
import { LinkRow } from './LinkRow';
import { LinksMissing } from './LinksMissing';
import { folderSettingsPath, LINKS_PATH } from './linksPaths';
import { useNewLinkSheet } from './NewLinkSheet';
import { folderOf } from './useFolders';
import { useLinks } from './useLinks';

/**
 * A Folder's screen (`/links/folders/:folderId`), back to «Ссылки»: its Links, newest first. «+»
 * saves a Link into it; «⋯» pins it («Закрепить» / «Открепить»), Mutes a Shared one («Без
 * уведомлений» / «Включить уведомления») and opens «Настройки». A Folder that goes while open (deleted, or made Private by its Owner) says so. Data only through
 * `useLinks()`.
 */
export function FolderPage() {
  const { t } = useTranslation();
  const { folderId } = useParams();
  const links = useLinks();
  const newLink = useNewLinkSheet(links, folderId);
  const folder = folderOf(links.folders.load, folderId);
  if (folder === undefined || links.load.status === 'loading') {
    return (
      <LinksMissing loading={links.load.status === 'loading'} text={t('links.folder.notFound')} />
    );
  }

  const inFolder = links.load.value.filter((link) => link.folderId === folder.id);
  return (
    <Page
      title={folder.name}
      back={{ to: LINKS_PATH, title: t('links.title') }}
      actions={
        <>
          <Button icon="add" label={t('links.newTitle')} onClick={newLink.open} />
          <NavMenu
            label={t('ui.more')}
            items={[
              {
                label: t(folder.pinned ? 'links.folder.unpin' : 'links.folder.pin'),
                onSelect: () => void links.folders.setPinned(folder.id, !folder.pinned),
              },
              ...(folder.visibility === 'SHARED'
                ? [
                    {
                      label: t(folder.muted ? 'links.folder.unmute' : 'links.folder.mute'),
                      onSelect: () => void links.folders.setMuted(folder.id, !folder.muted),
                    },
                  ]
                : []),
              { label: t('links.folder.settingsEntry'), to: folderSettingsPath(folder.id) },
            ]}
          />
        </>
      }
    >
      {newLink.sheet}
      {inFolder.length === 0 ? (
        <EmptyState>{t('links.folder.empty')}</EmptyState>
      ) : (
        <Sections>
          <GroupedSection label={t('links.title')}>
            {inFolder.map((link) => (
              <LinkRow key={link.id} link={link} />
            ))}
          </GroupedSection>
        </Sections>
      )}
    </Page>
  );
}
