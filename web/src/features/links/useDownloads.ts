import { useCallback, useEffect, useState } from 'react';
import { useServerReachable } from '@/shared/api';
import { deviceValue } from '@/shared/deviceStorage';
import { linkSource } from './linkAddress';
import { useAsking } from './useAsking';
import { hasKeptPage } from './useKeptPage';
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
    action: 'links.download',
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
 * Whether the server can get the Link's video: with a downloader, or by itself, as it does Threads',
 * which the downloader doesn't know (#314). Without either the Link says nothing of getting one.
 */
export function canGetVideo({ address }: Pick<Link, 'address'>, hasDownloader: boolean): boolean {
  return hasDownloader || isGotByServer(address);
}

function isGotByServer(address: string | null): boolean {
  return linkSource(address).kind === 'threads';
}

/**
 * Whether «⋯» offers to get the video: the server can, and never tried the Link's address. (One
 * without an address has a video, as its only content.)
 */
export function canAskForVideo(link: Link, hasDownloader: boolean): boolean {
  const { videoId, videoState, version } = link;
  return (
    canGetVideo(link, hasDownloader) &&
    version !== undefined &&
    typeof videoId !== 'string' &&
    typeof videoState !== 'string' &&
    // One the server gets itself comes with the Kept page, whose own asking is then the only one.
    (hasKeptPage(link) || !isGotByServer(link.address))
  );
}

/** What the server said last, so that offline the states show as they were. */
const stored = deviceValue('family-app.link-downloads');

/** Whether the server has a downloader; without one a Link says nothing of downloads (`canGetVideo`). */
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
  const { id } = link;
  const send = useCallback(async () => {
    await askForVideo(id);
    setAsked(true);
  }, [id, askForVideo]);
  const { failure, ask } = useAsking(send, 'links.video.downloadNeedsInternet');
  return { looking: asked && link.videoState === 'CHECKING', failure, ask };
}

export type AskingForVideo = ReturnType<typeof useAskForVideo>;
