import { PictureStrip } from '@/shared/ui';
import { postPictureUrl } from './keptPagesApi';
import { VideoSection } from './LinkVideo';
import type { KeptMedia, KeptPost } from './useKeptPage';
import type { Link } from './useLinks';

interface PostMediaProps {
  link: Link;
  post: KeptPost | undefined;
  /** The Link's video plays elsewhere on the screen, so it has no place here. */
  videoElsewhere?: boolean;
}

/**
 * What a post of a Link's Kept page shows, in the source's order: its pictures; the Link's own video,
 * once it is kept, to play here; its other videos as their covers, which open the source. Nothing of
 * a post with only text.
 */
export function PostMedia({ link, post, videoElsewhere = false }: PostMediaProps) {
  const { videoId } = link;
  const player =
    typeof videoId === 'string' ? (
      <VideoSection key={videoId} link={link} videoId={videoId} />
    ) : undefined;
  const plays = ({ linkVideo }: KeptMedia) => linkVideo === true && player !== undefined;
  const shown = (post?.media ?? []).filter((one) => !(videoElsewhere && plays(one)));
  const [first] = shown;
  if (first === undefined) return null;
  if (shown.length === 1 && plays(first)) return player;
  return (
    <PictureStrip
      items={shown.map((one) => ({ ...stripItem(one, link), ...(plays(one) && { player }) }))}
    />
  );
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
