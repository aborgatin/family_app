import { RowPicture, SourcePicture } from '@/shared/ui';
import { linkSource } from './linkAddress';
import type { Link } from './useLinks';

/**
 * The small picture of a Link: its page's, or its source's icon until that is loaded and without
 * one. It isn't kept on the device (spec #235), so without a connection the icon shows.
 */
export function LinkPicture({ link }: { link: Link }) {
  const picture =
    typeof link.pictureId === 'string'
      ? `/api/links/pictures/${encodeURIComponent(link.pictureId)}`
      : null;
  return (
    <RowPicture
      picture={<SourcePicture source={linkSource(link.address).kind} picture={picture} />}
    />
  );
}
