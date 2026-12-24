import { useCallback, useEffect, useState } from 'react';
import { uploadFailureMessages, useServerReachable, type ErrorMessage } from '@/shared/api';
import { deviceValue } from '@/shared/deviceStorage';
import type { Link, Links } from './useLinks';
import { downloadsVideos } from './videosApi';

/*
 * The downloader's side of a Link (spec #235, ticket #268): the server gets the video from the
 * Link's source, and says with the sync how far that is.
 */

/**
 * What there is to say of a video that isn't kept, on the Link's screen (`title`, and what can be
 * done then) and on its row; of anything else the server knows, nothing.
 */
const STATES = {
  DOWNLOADING: { title: 'links.video.downloading', row: 'links.video.rowDownloading' },
  WAITING_FOR_HOME: { title: 'links.video.waitingForHome', row: 'links.video.rowWaitingForHome' },
  LONG: {
    title: 'links.video.long',
    action: 'links.video.download',
    row: 'links.video.rowLong',
  },
  TOO_LARGE: { title: 'links.video.tooLarge', row: 'links.video.rowTooLarge' },
  FAILED: {
    title: 'links.video.failed',
    action: 'links.video.retry',
    row: 'links.video.rowFailed',
  },
} as const;
type DownloadState = (typeof STATES)[keyof typeof STATES];

const byName = new Map<string, DownloadState>(Object.entries(STATES));

export function downloadState({ videoState }: Link): DownloadState | undefined {
  return byName.get(videoState ?? '');
}

/**
 * Whether «⋯» offers to get the video: the server knows the Link, whose address it never tried. (One
 * without an address has a video, as its only content.)
 */
export function canAskForVideo({ videoId, videoState, version }: Link): boolean {
  return version !== undefined && typeof videoId !== 'string' && typeof videoState !== 'string';
}

/** What the server said last, so that offline the states show as they were. */
const stored = deviceValue('family-app.link-downloads');

/** Whether the server has a downloader; without one no Link says anything of downloads. */
export function useHasDownloader(): boolean {
  const reachable = useServerReachable();
  const [has, setHas] = useState(() => stored.read() === 'on');
  useEffect(() => {
    if (!reachable) return;
    let left = false;
    downloadsVideos()
      .then((downloads) => {
        stored.write(downloads ? 'on' : null);
        if (!left) setHas(downloads);
      })
      // As it was: without a connection nobody can say otherwise.
      .catch(() => undefined);
    return () => {
      left = true;
    };
  }, [reachable]);
  return has;
}

/**
 * Asks for the Link's video. `looking`: asked here, and the server doesn't know yet whether there is
 * one; `failure` is why asking didn't work, a missing connection first of all.
 */
export function useAskForVideo(link: Link, askForVideo: Links['askForVideo']) {
  const [asked, setAsked] = useState(false);
  const [failure, setFailure] = useState<ErrorMessage>();
  const { id } = link;
  const ask = useCallback(async () => {
    setFailure(undefined);
    try {
      await askForVideo(id);
      setAsked(true);
    } catch (error: unknown) {
      setFailure(uploadFailureMessages(error, [], 'links.video.downloadNeedsInternet').formMessage);
    }
  }, [id, askForVideo]);
  return { looking: asked && link.videoState === 'CHECKING', failure, ask };
}
