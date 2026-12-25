import type { TFunction } from 'i18next';
import { useEffect, useRef, useState, type KeyboardEvent, type ReactNode } from 'react';
import { useTranslation } from 'react-i18next';
import { CONTROL_FOCUS } from './fieldFocus';
import { Icon } from './Icon';

/** A picture of a `PictureStrip`, or a video by its cover. */
export interface StripItem {
  /** Where the picture is read from; `null` for a video without a cover. */
  src: string | null;
  /** In pixels, for its room before it is loaded; none when not known. */
  width?: number | null;
  height?: number | null;
  /** It is a video, which plays at this address, outside the app. */
  videoHref?: string;
  /** It is a video that plays right here, by this, in place of its picture. */
  player?: ReactNode;
}

interface PictureStripProps {
  /** In order; at least one. */
  items: readonly StripItem[];
}

const ROUND_BUTTON =
  'absolute top-1/2 flex size-9 -translate-y-1/2 cursor-pointer items-center justify-center ' +
  'rounded-full bg-picture-mark text-on-icon hover:opacity-85 active:opacity-70 ' +
  'disabled:invisible pointer-coarse:hidden';

/**
 * Pictures that belong together, one at a time across the column: swiped sideways, or moved by the
 * arrow keys, and with a fine pointer by buttons; «2/16» says which one shows. As high as its
 * tallest picture from the start, so nothing jumps while they load or as they are swiped. A video
 * shows its cover with a mark and opens at its source, or plays in its place until it is out of view.
 * A single picture just stands there.
 */
export function PictureStrip({ items }: PictureStripProps) {
  const { t } = useTranslation();
  const strip = useRef<HTMLDivElement>(null);
  /** Where a key or a button sent it, while it is on its way. */
  const goal = useRef<number>(undefined);
  const [place, setPlace] = useState(0);
  /** Read out: where it was sent. After a swipe VoiceOver reads the picture itself. */
  const [said, setSaid] = useState('');

  const count = items.length;
  const many = count > 1;
  const shown = Math.min(place, count - 1);
  const playing = items[shown]?.player !== undefined;

  // One that plays on out of view would only be heard.
  useEffect(() => {
    [...(strip.current?.children ?? [])].forEach((slide, index) => {
      if (index === shown) return;
      slide.querySelectorAll('video').forEach((video) => {
        if (!video.paused) video.pause();
      });
    });
  }, [shown]);

  function follow() {
    const element = strip.current;
    if (element === null || element.clientWidth === 0) return;
    const at = element.scrollLeft / element.clientWidth;
    if (goal.current !== undefined) {
      // On its way it passes others; a hair's breadth off is there.
      if (Math.abs(at - goal.current) > 0.02) return;
      goal.current = undefined;
    }
    setPlace(Math.round(at));
  }

  function moveTo(wanted: number) {
    const next = Math.max(0, Math.min(count - 1, wanted));
    const element = strip.current;
    if (element === null || next === shown) return;
    goal.current = next;
    setPlace(next);
    setSaid(nameOf(items[next], next + 1, count, t));
    element.scrollTo({ left: next * element.clientWidth });
  }

  function onKeyDown(event: KeyboardEvent) {
    // A player's own keys: they seek, or change how loud it is.
    if (event.target instanceof HTMLVideoElement) return;
    const targets: Partial<Record<string, number>> = {
      ArrowLeft: shown - 1,
      ArrowRight: shown + 1,
      Home: 0,
      End: count - 1,
    };
    const target = targets[event.key];
    if (target === undefined || event.altKey || event.ctrlKey || event.metaKey) return;
    event.preventDefault();
    moveTo(target);
  }

  /** The Member takes over: whatever way it was going, it follows them. */
  function letGo() {
    goal.current = undefined;
  }

  return (
    <div className="relative" onKeyDown={many ? onKeyDown : undefined}>
      <div
        ref={strip}
        role="group"
        aria-label={t('ui.pictures.label')}
        // What scrolls can be scrolled by keys (a single picture doesn't).
        tabIndex={many ? 0 : undefined}
        onScroll={follow}
        onPointerDown={letGo}
        onWheel={letGo}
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
          <MoveButton
            back
            label={t('ui.pictures.previous')}
            disabled={shown === 0}
            onClick={() => {
              moveTo(shown - 1);
            }}
          />
          <MoveButton
            label={t('ui.pictures.next')}
            disabled={shown === count - 1}
            onClick={() => {
              moveTo(shown + 1);
            }}
          />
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

/** «Фото 2 из 16»; a single one is only «Фото». */
function nameOf(item: StripItem | undefined, place: number, count: number, t: TFunction): string {
  if (item?.player !== undefined) return t('ui.pictures.playerOf', { place, count });
  const video = item?.videoHref !== undefined;
  if (count === 1) return t(video ? 'ui.pictures.video' : 'ui.pictures.picture');
  return t(video ? 'ui.pictures.videoOf' : 'ui.pictures.pictureOf', { place, count });
}

function Slide({ item, place, count }: { item: StripItem; place: number; count: number }) {
  const { t } = useTranslation();
  const { src, videoHref, player } = item;
  const name = nameOf(item, place, count, t);
  if (player !== undefined) {
    return (
      <div role="group" aria-label={name} className="flex size-full flex-col justify-center">
        {player}
      </div>
    );
  }
  if (videoHref === undefined) return <Picture src={src} name={name} />;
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

function Picture({ src, name }: { src: string | null; name: string }) {
  if (src === null) return null;
  return (
    <img
      src={src}
      alt={name}
      draggable={false}
      loading="lazy"
      className="size-full object-contain"
    />
  );
}

/** Beside the keys, for a pointer: not a stop of its own for Tab, and it leaves the focus alone. */
function MoveButton({
  back = false,
  label,
  disabled,
  onClick,
}: {
  back?: boolean;
  label: string;
  disabled: boolean;
  onClick: () => void;
}) {
  return (
    <button
      type="button"
      tabIndex={-1}
      aria-label={label}
      disabled={disabled}
      onMouseDown={(event) => {
        event.preventDefault();
      }}
      onClick={onClick}
      className={`${ROUND_BUTTON} ${back ? 'left-2' : 'right-2'}`}
    >
      <Icon name={back ? 'back' : 'chevron'} size={22} />
    </button>
  );
}
