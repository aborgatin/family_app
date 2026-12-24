import { api, ApiError, type UploadOptions } from '@/shared/api';

/*
 * The videos of Links (spec #235, ADR-0015): not part of sync, so uploading and playing need a
 * connection. The server makes a Link of an uploaded video, which the next pull brings; deleting
 * one goes through sync, as any change of a Link.
 */

const VIDEOS = '/api/links/videos';

/** What the file picker offers: MP4 and MOV. */
export const VIDEO_TYPES = 'video/mp4,video/quicktime,.mp4,.m4v,.mov';

/** The new Link an upload makes, in its Folder. */
export interface NewVideoLink {
  linkId: string;
  folderId: string;
  title: string | null;
  note: string | null;
}

/** Where a Link's video is played from. */
export function videoUrl(videoId: string): string {
  return `${VIDEOS}/${encodeURIComponent(videoId)}`;
}

/** Whether the server has a downloader, which gets videos from their sources. */
export async function downloadsVideos(): Promise<boolean> {
  return (await api.get<{ downloads?: boolean }>(VIDEOS)).downloads === true;
}

/** Has the server get the Link's video from its source, however long it is. */
export function requestDownload(linkId: string): Promise<void> {
  return api.post(`${VIDEOS}/downloads`, { linkId });
}

/** Bytes `start` to `end` of the video, both included. */
export function readVideo(
  videoId: string,
  start: number,
  end: number,
  signal: AbortSignal,
): Promise<Response> {
  return api.file(videoUrl(videoId), { range: `bytes=${String(start)}-${String(end)}`, signal });
}

/** Why the video can't be read now: resolves when it can. */
export function checkVideo(videoId: string): Promise<void> {
  return api.checkFile(videoUrl(videoId));
}

/**
 * Uploads a video. One the server would refuse for its size or for being no video is refused with
 * the same error before it is sent.
 */
export async function uploadVideo(
  link: NewVideoLink,
  file: File,
  options: UploadOptions,
): Promise<void> {
  const { maxBytes } = await api.get<{ maxBytes: number }>(VIDEOS);
  if (file.size > maxBytes) {
    throw new ApiError(413, 'link.video_too_large', { maxBytes });
  }
  // How every MP4 and MOV begins; what is inside only the server looks at.
  if ((await textOf(file.slice(4, 8))) !== 'ftyp') {
    throw new ApiError(415, 'link.video_unsupported');
  }
  const form = new FormData();
  // The server reads the form as it arrives: the file last, once it knows where it goes.
  form.append('linkId', link.linkId);
  form.append('folderId', link.folderId);
  if (link.title !== null) form.append('title', link.title);
  if (link.note !== null) form.append('note', link.note);
  form.append('file', file);
  await api.upload(VIDEOS, form, options);
}

function textOf(blob: Blob): Promise<string> {
  return new Promise((resolve, reject) => {
    const reader = new FileReader();
    reader.onload = () => {
      resolve(reader.result as string);
    };
    // The file went away since it was chosen.
    reader.onerror = () => {
      reject(new ApiError(0, 'unknown'));
    };
    reader.readAsText(blob, 'latin1');
  });
}
