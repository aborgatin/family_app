import type { ReactElement } from 'react';
import { useTranslation } from 'react-i18next';
import { PictureStrip, PictureViewer, type StripItem } from '@/shared/ui';
import { VideoSection } from './LinkVideo';
import { usePostPictures, type PostPicture } from './postPictures';
import type { KeptMedia, KeptPost } from './useKeptPage';
import type { Link } from './useLinks';
import { useOpenPicture } from './useOpenPicture';

interface PostMediaProps {
  link: Link;
  post: KeptPost | undefined;
  /** The Link's video plays elsewhere on the screen, so it has no place here. */
  videoElsewhere?: boolean;
}

/**
 * What a post of a Link's Kept page shows, in the source's order: its pictures, which open full
 * screen; the Link's own video, once it is kept, to play here; its other videos as their covers,
 * which open the source. Nothing of a post with only text.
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
  // Other pictures, as the page was got again, start anew: those before aren't kept any more, also
  // one still on its way.
  const pictures = shown.map(({ pictureId }) => pictureId).join();
  return (
    <Media
      key={pictures}
      link={link}
      media={shown}
      playerOf={(one) => (plays(one) ? player : undefined)}
    />
  );
}

interface MediaProps {
  link: Link;
  /** At least one. */
  media: readonly KeptMedia[];
  /** What plays the video here, if it does. */
  playerOf: (media: KeptMedia) => ReactElement | undefined;
}

function Media({ link, media, playerOf }: MediaProps) {
  const { t } = useTranslation();
  const { pictures, want } = usePostPictures();
  const { openId, open, close } = useOpenPicture();

  function stripItem(one: KeptMedia): StripItem {
    const { kind, pictureId, width, height } = one;
    const player = playerOf(one);
    return {
      ...shownAs(pictureId === null ? undefined : pictures.get(pictureId)),
      width,
      height,
      // A Link with a Kept page always has an address.
      ...(kind === 'VIDEO' && { videoHref: link.address ?? '' }),
      ...(player !== undefined && { player }),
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
  /** Has the picture of what is at a place in `shown` read; a player needs none. */
  const wantIn = (shown: readonly KeptMedia[]) => (place: number) => {
    const one = shown[place];
    if (one === undefined || playerOf(one) !== undefined) return;
    if (one.pictureId !== null) want(one.pictureId);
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
