import { useLocation, useNavigate } from 'react-router';

/**
 * Which picture of the screen is open full screen, by its id, if any. It is a step of its own in the
 * history, at the same address: the browser's back leaves the picture, not the screen under it, and
 * what the screen's own state says (where it was opened from) stays.
 */
export function useOpenPicture() {
  const { pathname, search, state } = useLocation() as {
    pathname: string;
    search: string;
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
      void navigate(-1);
    },
  };
}
