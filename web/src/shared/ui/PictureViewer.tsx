/* eslint reuse/sideways-scroll-has-own-swipes: off -- the viewer is a dialog, and no swipe back starts while one is open */
import * as Dialog from '@radix-ui/react-dialog';
import { useEffect, useRef, useSyncExternalStore } from 'react';
import { useTranslation } from 'react-i18next';
import { Button } from './Button';
import { nameOf, usePictureMoves, type StripItem } from './pictureMoves';
import { MoveButtons, Picture } from './PictureParts';

interface PictureViewerProps {
  /** Pictures only, in order; at least one. */
  items: readonly StripItem[];
  /** The place of the picture it opens at, from 0. */
  start: number;
  /** A picture is about to be seen: its place, from 0. */
  onNear?: (place: number) => void;
  /** «Назад» or Esc; called once. */
  onClose: () => void;
}

/**
 * Pictures that belong together full screen, over the screen they were opened from, which stays as
 * it was: one at a time, swiped sideways, or moved by the arrow keys, and with a fine pointer by
 * buttons; «2/16» says which one shows. The browser's own zoom works; while zoomed in, the finger
 * moves the picture and nothing else. A swipe past the first or the last does nothing. Mount it only
 * while open; the focus goes back to what had it.
 */
export function PictureViewer({ items, start, onNear, onClose }: PictureViewerProps) {
  const { t } = useTranslation();
  const { scroller, shown, said, moveTo, onKeyDown, following } = usePictureMoves(items, {
    start,
    onNear,
  });
  const zoomed = useZoomed();
  useStillPage();
  const opener = useRef<Element | null>(null);
  const closing = useRef(false);
  const count = items.length;
  const many = count > 1;

  function close() {
    // Leaving takes a moment, and a second tap would leave the screen under it too.
    if (closing.current) return;
    closing.current = true;
    onClose();
  }

  return (
    <Dialog.Root
      open
      onOpenChange={(open) => {
        if (!open) close();
      }}
    >
      <Dialog.Portal>
        {/* No `Dialog.Overlay`: it would keep the finger from moving a zoomed picture. */}
        <Dialog.Content
          aria-describedby={undefined}
          onKeyDown={onKeyDown}
          onOpenAutoFocus={(event) => {
            event.preventDefault();
            opener.current = document.activeElement;
            (event.currentTarget as HTMLElement | null)?.focus();
          }}
          onCloseAutoFocus={(event) => {
            event.preventDefault();
            // Without scrolling: the page is where it was.
            if (opener.current instanceof HTMLElement) {
              opener.current.focus({ preventScroll: true });
            }
          }}
          className="fixed inset-0 z-50 flex flex-col bg-background text-label outline-none"
        >
          <Dialog.Title className="sr-only">
            {nameOf(items[shown], shown + 1, count, t)}
          </Dialog.Title>
          <header
            className={
              'grid min-h-11 shrink-0 grid-cols-[1fr_auto_1fr] items-center gap-2 px-safe-2 pt-bar ' +
              (zoomed ? '' : 'touch-pinch-zoom')
            }
          >
            <div className="flex">
              <Button icon="back" onClick={close}>
                {t('ui.back')}
              </Button>
            </div>
            {many && (
              <p aria-hidden="true" className="text-body font-semibold tabular-nums">
                {t('ui.pictures.place', { place: shown + 1, count })}
              </p>
            )}
          </header>
          <div className="relative min-h-0 flex-1">
            <div
              ref={scroller}
              role="group"
              aria-label={t('ui.pictures.label')}
              // The keys work from anywhere in the viewer: no stop of its own.
              tabIndex={-1}
              {...following}
              className={
                'flex size-full snap-x snap-mandatory overflow-y-hidden overscroll-contain ' +
                'scroll-smooth pb-safe-0 outline-none [scrollbar-width:none] ' +
                (zoomed ? 'overflow-x-hidden' : 'touch-pan-x touch-pinch-zoom overflow-x-auto')
              }
            >
              {items.map((item, index) => (
                // A picture never moves among its post's, so its place is its key.
                <div key={index} className="h-full w-full shrink-0 snap-center snap-always">
                  <Picture
                    src={item.src}
                    name={nameOf(item, index + 1, count, t)}
                    message={item.message}
                  />
                </div>
              ))}
            </div>
            {many && (
              <>
                <p role="status" className="sr-only">
                  {said}
                </p>
                <MoveButtons shown={shown} count={count} moveTo={moveTo} />
              </>
            )}
          </div>
        </Dialog.Content>
      </Dialog.Portal>
    </Dialog.Root>
  );
}

/** Whether the page is zoomed in, by two fingers or a trackpad. */
function useZoomed(): boolean {
  return useSyncExternalStore(subscribeToZoom, isZoomed);
}

function subscribeToZoom(listener: () => void) {
  const viewport = window.visualViewport;
  viewport?.addEventListener('resize', listener);
  return () => {
    viewport?.removeEventListener('resize', listener);
  };
}

function isZoomed(): boolean {
  // Two fingers that let go rarely leave it at exactly 1.
  return (window.visualViewport?.scale ?? 1) > 1.01;
}

/** The page under what is open doesn't scroll, so it is where it was once that closes. */
function useStillPage() {
  useEffect(() => {
    const { style } = document.documentElement;
    const before = style.overflow;
    style.overflow = 'hidden';
    return () => {
      style.overflow = before;
    };
  }, []);
}
