import { useEffect } from 'react';
import { useLocation, useNavigate, type NavigateFunction } from 'react-router';
import { hasKeptPage, picturesOf, type KeptPage } from './useKeptPage';
import type { Links } from './useLinks';

/**
 * The step in the history (its location's `key`) being left. Leaving takes a moment, in which the
 * Member may close a picture that goes just then: a second step back would leave the screen too.
 */
let leaving: string | undefined;

function leave(key: string, navigate: NavigateFunction) {
  if (leaving === key) return;
  leaving = key;
  void navigate(-1);
}

/**
 * Which picture of the screen is open full screen, by its id, if any. It is a step of its own in the
 * history, at the same address: the browser's back leaves the picture, not the screen under it, and
 * what the screen's own state says (where it was opened from) stays. Its screen calls
 * `useLeaveGonePicture`.
 */
export function useOpenPicture() {
  const { pathname, search, key, state } = useLocation() as {
    pathname: string;
    search: string;
    key: string;
    state: unknown;
  };
  const navigate = useNavigate();
  const own = typeof state === 'object' && state !== null ? state : {};
  return {
    openId: 'openPicture' in own ? own.openPicture : undefined,
    open: (pictureId: string) => {
      void navigate(pathname + search, { state: { ...own, openPicture: pictureId } });
    },
    close: () => {
      leave(key, navigate);
    },
  };
}

/**
 * Steps back from a picture that goes while it is open, as its Kept page is got again or deleted, or
 * its Link is: nothing shows it any more, and the next back would do nothing. Call it once a screen,
 * with its Link's `useKeptPage`; what this device hasn't read or pulled yet isn't gone.
 */
export function useLeaveGonePicture(
  { load }: Links,
  linkId: string | undefined,
  page: KeptPage | null | undefined,
): void {
  const { openId } = useOpenPicture();
  const { key } = useLocation();
  const navigate = useNavigate();
  const link = load.status === 'ready' ? load.value.find(({ id }) => id === linkId) : undefined;
  // The Link says that it has a Kept page: that one is still to come.
  const toCome = page === undefined || (page === null && link !== undefined && hasKeptPage(link));
  const there = link !== undefined && page ? picturesOf(page) : [];
  const gone =
    openId !== undefined &&
    load.status === 'ready' &&
    !toCome &&
    !there.some((id) => id === openId);
  useEffect(() => {
    // Left by now: the browser's forward may lead there again.
    if (leaving !== key) leaving = undefined;
    if (gone) leave(key, navigate);
  }, [gone, key, navigate]);
}
