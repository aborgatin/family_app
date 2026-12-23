import { ListRow } from '@/shared/ui';
import { linkSource } from './linkAddress';
import { LinkPicture } from './LinkPicture';
import { linkPath } from './linksPaths';
import { shownName, type Link } from './useLinks';

interface LinkRowProps {
  link: Link;
  /** Names the Link's Folder before its source, in the search's results. */
  showFolder?: boolean;
  /** Goes into the history entry of the Link's screen (`openedFrom`). */
  state?: unknown;
}

/**
 * A row opening a Link's screen: its page's small picture or its source's icon, its name
 * (`shownName`) and its source.
 */
export function LinkRow({ link, showFolder = false, state }: LinkRowProps) {
  const source = linkSource(link.address);
  return (
    <ListRow
      to={linkPath(link.id)}
      state={state}
      leading={<LinkPicture link={link} />}
      title={shownName(link)}
      subtitle={showFolder ? `${link.folder.name} · ${source.name}` : source.name}
    />
  );
}
