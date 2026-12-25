import { useTranslation } from 'react-i18next';
import { PictureStrip, PictureViewer, type StripItem } from '@/shared/ui';
import { usePostPictures, type PostPicture } from './postPictures';
import type { KeptMedia, KeptPost } from './useKeptPage';
import type { Link } from './useLinks';
import { useOpenPicture } from './useOpenPicture';

/**
 * What a post of a Link's Kept page shows, in the source's order: its pictures, which open full
 * screen, and its videos as their covers, which open the source. Nothing of a post with only text.
 */
export function PostMedia({ link, post }: { link: Link; post: KeptPost | undefined }) {
  if (post === undefined || post.media.length === 0) return null;
  // Other pictures, as the page was got again, start anew: those before aren't kept any more, also
  // one still on its way.
  const pictures = post.media.map(({ pictureId }) => pictureId).join();
  return <Media key={pictures} link={link} media={post.media} />;
}

function Media({ link, media }: { link: Link; media: readonly KeptMedia[] }) {
  const { t } = useTranslation();
  const { pictures, want } = usePostPictures();
  const { openId, open, close } = useOpenPicture();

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
  /** Has the picture of what is at a place in `shown` read. */
  const wantIn = (shown: readonly KeptMedia[]) => (place: number) => {
    const pictureId = shown[place]?.pictureId;
    if (typeof pictureId === 'string') want(pictureId);
  };

  // A video has no place full screen.
  const alone = media.filter(({ kind }) => kind === 'PICTURE');
  const start = alone.findIndex(({ pictureId }) => pictureId !== null && pictureId === openId);
  return (
    <>
      <PictureStrip
        items={media.map(stripItem)}
        onNear={wantIn(media)}
        onOpen={(place) => {
          const pictureId = media[place]?.pictureId;
          if (typeof pictureId === 'string') open(pictureId);
        }}
      />
      {start >= 0 && (
        <PictureViewer
          items={alone.map(stripItem)}
          start={start}
          onNear={wantIn(alone)}
          onClose={close}
        />
      )}
    </>
  );
}
