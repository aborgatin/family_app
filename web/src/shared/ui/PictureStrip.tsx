import { useRef, type KeyboardEvent } from 'react';
import { useTranslation } from 'react-i18next';
import { CONTROL_FOCUS } from './fieldFocus';
import { Icon } from './Icon';
import { useNearWindow } from './nearWindow';
import { nameOf, usePictureMoves, type StripItem } from './pictureMoves';
import { MoveButtons, Picture } from './PictureParts';
import { OWN_SWIPES } from './swipeAreas';

export type { StripItem };

interface PictureStripProps {
  /** In order; at least one. */
  items: readonly StripItem[];
  /** A picture that shows is about to be seen: the place of its item, from 0. */
  onNear?: (place: number) => void;
  /** Opens the picture at this place, from 0; a video opens at its source by itself. */
  onOpen?: (place: number) => void;
}

/**
 * Pictures that belong together, one at a time across the column: swiped sideways, or moved by the
 * arrow keys, and with a fine pointer by buttons; «2/16» says which one shows. As high as its
 * tallest picture from the start, so nothing jumps while they load or as they are swiped. A video
 * shows its cover with a mark and opens at its source, or plays in its place until it is out of view;
 * a picture opens by a tap, or by Enter, with `onOpen`. A single picture has nothing to move or count.
 */
export function PictureStrip({ items, onNear, onOpen }: PictureStripProps) {
  const { t } = useTranslation();
  const frame = useRef<HTMLDivElement>(null);
  const { scroller, shown, said, moveTo, onKeyDown, following } = usePictureMoves(items, {
    active: useNearWindow(frame),
    onNear,
  });
  const count = items.length;
  const many = count > 1;
  const playing = items[shown]?.player !== undefined;

  /** Enter on the strip itself: what is in it has its own. */
  function openShown(event: KeyboardEvent) {
    if (event.key !== 'Enter' || event.target !== event.currentTarget) return;
    const item = items[shown];
    if (item !== undefined && opens(item)) onOpen?.(shown);
  }

  return (
    <div
      ref={frame}
      {...(many && OWN_SWIPES)}
      className="relative"
      onKeyDown={many ? onKeyDown : undefined}
    >
      <div
        ref={scroller}
        role="group"
        aria-label={t('ui.pictures.label')}
        // What scrolls can be scrolled by keys (a single picture doesn't).
        tabIndex={many ? 0 : undefined}
        onKeyDown={openShown}
        {...following}
        style={{ aspectRatio: String(shape(items)) }}
        className={
          'flex max-h-[70dvh] min-h-44 w-full snap-x snap-mandatory overflow-x-auto ' +
          'overflow-y-hidden overscroll-x-contain scroll-smooth rounded-2xl bg-fill ' +
          `[scrollbar-width:none] ${CONTROL_FOCUS}`
        }
      >
        {items.map((item, index) => (
          // A picture never moves among its post's, so its place is its key.
          <div key={index} className="h-full w-full shrink-0 snap-center snap-always">
            <Slide
              item={item}
              place={index + 1}
              count={count}
              onOpen={
                onOpen &&
                (() => {
                  onOpen(index);
                })
              }
            />
          </div>
        ))}
      </div>
      {many && (
        <>
          <p
            aria-hidden="true"
            className={
              'pointer-events-none absolute right-2 rounded-full bg-picture-mark px-2 py-0.5 ' +
              // A player has its controls at the bottom.
              `text-footnote text-on-icon tabular-nums ${playing ? 'top-2' : 'bottom-2'}`
            }
          >
            {t('ui.pictures.place', { place: shown + 1, count })}
          </p>
          <p role="status" className="sr-only">
            {said}
          </p>
          <MoveButtons shown={shown} count={count} moveTo={moveTo} />
        </>
      )}
    </div>
  );
}

/** The width of the room by its height: that of the tallest picture; square when none is known. */
function shape(items: readonly StripItem[]): number {
  const shapes = items.flatMap(({ width, height }) =>
    typeof width === 'number' && typeof height === 'number' && width > 0 && height > 0
      ? [width / height]
      : [],
  );
  return shapes.length === 0 ? 1 : Math.min(...shapes);
}

/** Whether it is a picture, and there or on its way: one that isn't there has nothing to open. */
function opens({ videoHref, message }: StripItem): boolean {
  return videoHref === undefined && message === undefined;
}

/** What a tap opens. The strip cuts what is outside it, the outline too. */
const SLIDE = `relative block size-full rounded-2xl ${CONTROL_FOCUS} -outline-offset-2!`;

function Slide({
  item,
  place,
  count,
  onOpen,
}: {
  item: StripItem;
  place: number;
  count: number;
  onOpen: (() => void) | undefined;
}) {
  const { t } = useTranslation();
  const { src, message, videoHref, player } = item;
  const name = nameOf(item, place, count, t);
  if (player !== undefined) {
    return (
      <div role="group" aria-label={name} className="flex size-full flex-col justify-center">
        {player}
      </div>
    );
  }
  if (videoHref === undefined) {
    if (onOpen === undefined || !opens(item)) {
      return <Picture src={src} name={name} message={message} />;
    }
    return (
      <button
        type="button"
        aria-label={name}
        // Among several the strip is the stop for Tab, and Enter there opens the one on show.
        tabIndex={count > 1 ? -1 : undefined}
        onClick={(event) => {
          // Safari leaves the focus alone, and it is to come back here.
          event.currentTarget.focus({ preventScroll: true });
          onOpen();
        }}
        className={`${SLIDE} cursor-zoom-in`}
      >
        <Picture src={src} name="" />
      </button>
    );
  }
  return (
    <a
      href={videoHref}
      target="_blank"
      rel="noopener noreferrer"
      aria-label={name}
      className={SLIDE}
    >
      <Picture src={src} name="" />
      <span className="absolute inset-0 flex items-center justify-center">
        <span className="flex size-14 items-center justify-center rounded-full bg-picture-mark text-on-icon">
          <Icon name="play" size={28} />
        </span>
      </span>
    </a>
  );
}
