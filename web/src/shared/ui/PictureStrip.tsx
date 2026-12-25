import { useRef } from 'react';
import { useTranslation } from 'react-i18next';
import { CONTROL_FOCUS } from './fieldFocus';
import { Icon } from './Icon';
import { useNearWindow } from './nearWindow';
import { nameOf, usePictureMoves, type StripItem } from './pictureMoves';
import { MoveButtons, Picture } from './PictureParts';

export type { StripItem };

interface PictureStripProps {
  /** In order; at least one. */
  items: readonly StripItem[];
  /** A picture that shows is about to be seen: the place of its item, from 0. */
  onNear?: (place: number) => void;
}

/**
 * Pictures that belong together, one at a time across the column: swiped sideways, or moved by the
 * arrow keys, and with a fine pointer by buttons; «2/16» says which one shows. As high as its
 * tallest picture from the start, so nothing jumps while they load or as they are swiped. A video
 * shows its cover with a mark and opens at its source. A single picture just stands there.
 */
export function PictureStrip({ items, onNear }: PictureStripProps) {
  const { t } = useTranslation();
  const frame = useRef<HTMLDivElement>(null);
  const { scroller, shown, said, moveTo, onKeyDown, following } = usePictureMoves(items, {
    active: useNearWindow(frame),
    onNear,
  });
  const count = items.length;
  const many = count > 1;

  return (
    <div ref={frame} className="relative" onKeyDown={many ? onKeyDown : undefined}>
      <div
        ref={scroller}
        role="group"
        aria-label={t('ui.pictures.label')}
        // What scrolls can be scrolled by keys (a single picture doesn't).
        tabIndex={many ? 0 : undefined}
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
            <Slide item={item} place={index + 1} count={count} />
          </div>
        ))}
      </div>
      {many && (
        <>
          <p
            aria-hidden="true"
            className={
              'pointer-events-none absolute right-2 bottom-2 rounded-full bg-picture-mark px-2 ' +
              'py-0.5 text-footnote text-on-icon tabular-nums'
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

function Slide({ item, place, count }: { item: StripItem; place: number; count: number }) {
  const { t } = useTranslation();
  const { src, message, videoHref } = item;
  const name = nameOf(item, place, count, t);
  if (videoHref === undefined) return <Picture src={src} name={name} message={message} />;
  return (
    <a
      href={videoHref}
      target="_blank"
      rel="noopener noreferrer"
      aria-label={name}
      // The strip cuts what is outside it, the outline too.
      className={`relative block size-full rounded-2xl ${CONTROL_FOCUS} -outline-offset-2!`}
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
