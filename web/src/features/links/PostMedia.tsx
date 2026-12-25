import { PictureStrip } from '@/shared/ui';
import { postPictureUrl } from './keptPagesApi';
import type { KeptMedia, KeptPost } from './useKeptPage';
import type { Link } from './useLinks';

/**
 * What a post of a Link's Kept page shows, in the source's order: its pictures, and its videos as
 * their covers, which open the source. Nothing of a post with only text.
 */
export function PostMedia({ link, post }: { link: Link; post: KeptPost | undefined }) {
  if (post === undefined || post.media.length === 0) return null;
  return <PictureStrip items={post.media.map((one) => stripItem(one, link))} />;
}

function stripItem({ kind, pictureId, width, height }: KeptMedia, link: Link) {
  return {
    src: pictureId === null ? null : postPictureUrl(pictureId),
    width,
    height,
    // A Link with a Kept page always has an address.
    ...(kind === 'VIDEO' && { videoHref: link.address ?? '' }),
  };
}
