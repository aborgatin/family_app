import type { TFunction } from 'i18next';
import {
  useCallback,
  useEffect,
  useRef,
  useState,
  type KeyboardEvent,
  type ReactNode,
} from 'react';
import { useTranslation } from 'react-i18next';

/** A picture of a `PictureStrip` or a `PictureViewer`, or in a strip a video by its cover. */
export interface StripItem {
  /** Where the picture is read from; `null` while it isn't there, or for a video without a cover. */
  src: string | null;
  /** Already translated: why the picture isn't there, in its place. */
  message?: string;
  /** In pixels, for its room before it is loaded; none when not known. */
  width?: number | null;
  height?: number | null;
  /** It is a video, which plays at this address, outside the app. */
  videoHref?: string;
  /** In a strip, a video that plays right here, by this, in place of its picture. */
  player?: ReactNode;
}

/** «Фото 2 из 16»; a single one is only «Фото». */
export function nameOf(
  item: StripItem | undefined,
  place: number,
  count: number,
  t: TFunction,
): string {
  if (item?.player !== undefined) return t('ui.pictures.playerOf', { place, count });
  const video = item?.videoHref !== undefined;
  if (count === 1) return t(video ? 'ui.pictures.video' : 'ui.pictures.picture');
  return t(video ? 'ui.pictures.videoOf' : 'ui.pictures.pictureOf', { place, count });
}

/**
 * Pictures one at a time, side by side in an element that scrolls and stops at each (`scroller`):
 * which one shows (`shown`, from 0), following the finger, and moving by keys and buttons, no
 * further than the ends. `start`: the one it opens at. `onNear` names the places about to be seen,
 * the one that shows and those beside it, while `active`; it may be called again for the same.
 */
export function usePictureMoves(
  items: readonly StripItem[],
  {
    start = 0,
    active = true,
    onNear,
  }: { start?: number; active?: boolean; onNear?: ((place: number) => void) | undefined },
) {
  const { t } = useTranslation();
  const element = useRef<HTMLDivElement>(null);
  /** Where a key or a button sent it, while it is on its way. */
  const goal = useRef<number>(undefined);
  const [place, setPlace] = useState(start);
  /** Read out: where it was sent. After a swipe VoiceOver reads the picture itself. */
  const [said, setSaid] = useState('');

  const count = items.length;
  const shown = Math.min(place, count - 1);

  const [first] = useState(start);
  const scroller = useCallback(
    (attached: HTMLDivElement | null) => {
      element.current = attached;
      if (attached !== null && first > 0) {
        attached.scrollTo({ left: first * attached.clientWidth, behavior: 'instant' });
      }
    },
    [first],
  );

  useEffect(() => {
    if (!active) return;
    for (let near = Math.max(0, shown - 1); near <= Math.min(count - 1, shown + 1); near++) {
      onNear?.(near);
    }
  }, [active, shown, count, onNear]);

  // One that plays on out of view would only be heard.
  useEffect(() => {
    [...(element.current?.children ?? [])].forEach((slide, index) => {
      if (index === shown) return;
      slide.querySelectorAll('video').forEach((video) => {
        if (!video.paused) video.pause();
      });
    });
  }, [shown]);

  function follow() {
    const { current } = element;
    if (current === null || current.clientWidth === 0) return;
    const at = current.scrollLeft / current.clientWidth;
    if (goal.current !== undefined) {
      // On its way it passes others; a hair's breadth off is there.
      if (Math.abs(at - goal.current) > 0.02) return;
      goal.current = undefined;
    }
    setPlace(Math.round(at));
  }

  function moveTo(wanted: number) {
    const next = Math.max(0, Math.min(count - 1, wanted));
    const { current } = element;
    if (current === null || next === shown) return;
    goal.current = next;
    setPlace(next);
    setSaid(nameOf(items[next], next + 1, count, t));
    current.scrollTo({ left: next * current.clientWidth });
    // The focus doesn't stay on one that is out of sight now.
    const { activeElement } = document;
    if (activeElement !== current && current.contains(activeElement)) {
      current.focus({ preventScroll: true });
    }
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

  return {
    scroller,
    shown,
    said,
    moveTo,
    onKeyDown,
    /** For the element that scrolls. */
    following: { onScroll: follow, onPointerDown: letGo, onWheel: letGo },
  };
}
