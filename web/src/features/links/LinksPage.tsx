import { memo, useDeferredValue, useState } from 'react';
import { useTranslation } from 'react-i18next';
import { useSearchParams } from 'react-router';
import { formatFileSize } from '@/shared/numbers';
import {
  Button,
  EmptyState,
  GroupedSection,
  IconSquare,
  ListRow,
  openedFrom,
  Page,
  SearchField,
  Sections,
} from '@/shared/ui';
import { useDeviceVideosSize } from './deviceVideos';
import { FolderRow } from './FolderRow';
import { LinkRow } from './LinkRow';
import { DEVICE_VIDEOS_PATH, SEARCH_PARAM, searchPath } from './linksPaths';
import { useNewFolderSheet } from './NewFolderSheet';
import { useNewLinkSheet } from './NewLinkSheet';
import type { ShownFolder } from './useFolders';
import { useKeptPageKeys, type KeptPageKeys } from './useKeptPage';
import { findLinks, useLinks, type Link } from './useLinks';

interface LinksPageProps {
  /** Path of Home, the way back. */
  homePath: string;
}

/**
 * «Ссылки» (`/links`): the search over every Link the Member sees, then their pinned Folders under
 * «Закреплённые» and the others under «Папки», with «Новая папка» last; «+» in the nav bar saves a
 * Link. While the search has text, what it finds takes the Folders' place, each result naming its
 * Folder. Under the Folders, while this device holds videos, «Видео на устройстве» with their size.
 * The text is kept in the address (`?q=`), so back from a found Link finds it again. Data
 * only through `useLinks()`.
 */
export function LinksPage({ homePath }: LinksPageProps) {
  const { t } = useTranslation();
  const links = useLinks();
  const videosSize = useDeviceVideosSize();
  const [params, setParams] = useSearchParams();
  // Its own state: the address follows it, too late for a field being typed into.
  const [text, setText] = useState(params.get(SEARCH_PARAM) ?? '');
  const newLink = useNewLinkSheet(links);
  const newFolder = useNewFolderSheet();
  const folders = links.folders.load;
  // Behind the field while many rows are drawn, so typing never waits for them.
  const sought = useDeferredValue(text);
  const searching = sought.trim() !== '';

  function search(value: string) {
    setText(value);
    setParams(value === '' ? {} : { [SEARCH_PARAM]: value }, { replace: true });
  }

  return (
    <Page
      title={t('links.title')}
      back={{ to: homePath, title: t('app.name') }}
      actions={<Button icon="add" label={t('links.newTitle')} onClick={newLink.open} />}
    >
      {newLink.sheet}
      {newFolder.sheet}
      {folders.status === 'loading' || links.load.status === 'loading' ? (
        <EmptyState role="status">{t('common.loading')}</EmptyState>
      ) : folders.value.length === 0 ? (
        <EmptyState
          icon="link"
          action={<Button onClick={newFolder.open}>{t('links.folder.newTitle')}</Button>}
        >
          {t('links.folder.none')}
        </EmptyState>
      ) : (
        <Sections>
          <SearchField label={t('links.search')} value={text} onChange={search} />
          {searching ? (
            <Found links={links.load.value} text={sought} />
          ) : (
            <>
              <Folders
                folders={folders.value}
                links={links.load.value}
                onNewFolder={newFolder.open}
              />
              {videosSize > 0 && (
                <GroupedSection>
                  <ListRow
                    leading={<IconSquare icon="video" color="indigo" />}
                    title={t('links.video.device.title')}
                    value={formatFileSize(videosSize)}
                    to={DEVICE_VIDEOS_PATH}
                  />
                </GroupedSection>
              )}
            </>
          )}
        </Sections>
      )}
    </Page>
  );
}

const NOT_READ: KeptPageKeys = new Map();

/**
 * What the search finds in all the `links`, newest first, or «Ничего не нашлось», which waits for
 * the Kept pages to be read. `memo`: a letter typed doesn't draw what the last one found again.
 */
const Found = memo(function Found({ links, text }: { links: readonly Link[]; text: string }) {
  const { t } = useTranslation();
  const keptPages = useKeptPageKeys();
  const found = findLinks(links, keptPages ?? NOT_READ, text, t);
  if (found.length === 0) {
    return keptPages && <EmptyState role="status">{t('links.nothingFound')}</EmptyState>;
  }
  const back = openedFrom({ to: searchPath(text), title: t('links.title') });
  return (
    <GroupedSection header={t('links.found')}>
      {found.map((link) => (
        <LinkRow key={link.id} link={link} showFolder state={back} />
      ))}
    </GroupedSection>
  );
});

interface FoldersProps {
  /** In their order: the pinned ones first. */
  folders: readonly ShownFolder[];
  links: readonly Link[];
  onNewFolder: () => void;
}

/** «Закреплённые», when there are any, and «Папки» with «Новая папка» last. */
function Folders({ folders, links, onNewFolder }: FoldersProps) {
  const { t } = useTranslation();
  const counts = new Map<string, number>();
  for (const { folderId } of links) counts.set(folderId, (counts.get(folderId) ?? 0) + 1);
  const pinned = folders.filter((folder) => folder.pinned);
  const row = (folder: ShownFolder) => (
    <FolderRow key={folder.id} folder={folder} count={counts.get(folder.id) ?? 0} />
  );
  return (
    <>
      {pinned.length > 0 && (
        <GroupedSection header={t('links.folder.pinned')}>{pinned.map(row)}</GroupedSection>
      )}
      <GroupedSection header={t('links.folder.list')}>
        {folders.filter((folder) => !folder.pinned).map(row)}
        <ListRow accent title={t('links.folder.newTitle')} onClick={onNewFolder} />
      </GroupedSection>
    </>
  );
}
