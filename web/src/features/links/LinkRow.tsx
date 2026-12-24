import { useTranslation } from 'react-i18next';
import { ListRow } from '@/shared/ui';
import { linkSource } from './linkAddress';
import { LinkPicture } from './LinkPicture';
import { linkPath } from './linksPaths';
import { downloadState } from './useDownloads';
import { shownName, type Link } from './useLinks';

const DOWNLOADS = {
  DOWNLOADING: 'links.video.rowDownloading',
  WAITING_FOR_HOME: 'links.video.rowWaitingForHome',
  LONG: 'links.video.rowLong',
  TOO_LARGE: 'links.video.rowTooLarge',
  FAILED: 'links.video.rowFailed',
} as const;

interface LinkRowProps {
  link: Link;
  /** Names the Link's Folder before its source, in the search's results. */
  showFolder?: boolean;
  /** Goes into the history entry of the Link's screen (`openedFrom`). */
  state?: unknown;
}

/**
 * A row opening a Link's screen: its page's small picture or its source's icon, its name
 * (`shownName`) and its source, and in short what there is to say of its video: kept, or how far the
 * server is with getting it.
 */
export function LinkRow({ link, showFolder = false, state }: LinkRowProps) {
  const { t } = useTranslation();
  const name = linkSource(link.address).name ?? t('links.fromPhone');
  const download = downloadState(link);
  const kept = typeof link.videoId === 'string' ? 'links.video.kept' : undefined;
  const video = download === undefined ? kept : DOWNLOADS[download];
  const source = video === undefined ? name : t(video, { source: name });
  return (
    <ListRow
      to={linkPath(link.id)}
      state={state}
      leading={<LinkPicture link={link} />}
      title={shownName(link, t)}
      subtitle={showFolder ? `${link.folder.name} · ${source}` : source}
    />
  );
}
