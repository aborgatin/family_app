import { useTranslation } from 'react-i18next';
import { Icon, ListRow } from '@/shared/ui';
import { useDeviceVideos } from './deviceVideos';
import { linkSource } from './linkAddress';
import { LinkPicture } from './LinkPicture';
import { linkPath } from './linksPaths';
import { downloadState } from './useDownloads';
import { keptPageMark } from './useKeptPage';
import { rowDescription, shownName, type Link } from './useLinks';

interface LinkRowProps {
  link: Link;
  /** Names the Link's Folder before its source, in the search's results. */
  showFolder?: boolean;
  /** Goes into the history entry of the Link's screen (`openedFrom`). */
  state?: unknown;
}

/**
 * A row opening a Link's screen: its page's small picture or its source's icon, its name
 * (`shownName`), one line of how its description goes on after that (`rowDescription`) and its
 * source, and in short what there is to say of its Kept page (a thread's «25 постов», a post's «16 фото») and of its
 * video: kept, or how far the server is with getting it. A mark at the right says that the video is on this device (#296).
 */
export function LinkRow({ link, showFolder = false, state }: LinkRowProps) {
  const { t } = useTranslation();
  const { copies } = useDeviceVideos();
  const onDevice = typeof link.videoId === 'string' && copies?.has(link.videoId) === true;
  const name = linkSource(link.address).name ?? t('links.fromPhone');
  const kept = typeof link.videoId === 'string' ? 'links.video.kept' : undefined;
  const video = downloadState(link)?.row ?? kept;
  const marks = [keptPageMark(link, t), video && t(video)].filter((mark) => mark !== undefined);
  const source = marks.length === 0 ? name : `${name} · ${marks.join(', ')}`;
  return (
    <ListRow
      to={linkPath(link.id)}
      state={state}
      leading={<LinkPicture link={link} />}
      title={shownName(link, t)}
      excerpt={rowDescription(link) ?? undefined}
      subtitle={showFolder ? `${link.folder.name} · ${source}` : source}
      {...(onDevice && {
        value: <Icon name="onDevice" size={20} />,
        spokenText: t('links.video.device.onRow'),
      })}
    />
  );
}
