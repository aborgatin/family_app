import { useTranslation } from 'react-i18next';
import { PictureStrip, type StripItem } from '@/shared/ui';
import { usePostPictures, type PostPicture } from './postPictures';
import type { KeptMedia, KeptPost } from './useKeptPage';
import type { Link } from './useLinks';

/**
 * What a post of a Link's Kept page shows, in the source's order: its pictures, and its videos as
 * their covers, which open the source. Nothing of a post with only text.
 */
export function PostMedia({ link, post }: { link: Link; post: KeptPost | undefined }) {
  if (post === undefined || post.media.length === 0) return null;
  return <Media link={link} media={post.media} />;
}

function Media({ link, media }: { link: Link; media: readonly KeptMedia[] }) {
  const { t } = useTranslation();
  const { pictures, want } = usePostPictures();

  function stripItem({ kind, pictureId, width, height }: KeptMedia): StripItem {
    return {
      ...shownAs(pictureId === null ? undefined : pictures.get(pictureId)),
      width,
      height,
      // A Link with a Kept page always has an address.
      ...(kind === 'VIDEO' && { videoHref: link.address ?? '' }),
    };
  }
  function shownAs(picture: PostPicture | undefined) {
    if (typeof picture === 'object') return picture;
    // Still on its way: nothing to say yet.
    if (picture === undefined) return { src: null };
    return {
      src: null,
      message: t(picture === 'waiting' ? 'links.page.pictureLater' : 'links.page.pictureGone'),
    };
  }

  return (
    <PictureStrip
      items={media.map(stripItem)}
      onNear={(place) => {
        const pictureId = media[place]?.pictureId;
        if (typeof pictureId === 'string') want(pictureId);
      }}
    />
  );
}
