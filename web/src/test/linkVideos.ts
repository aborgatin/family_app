import { http, HttpResponse } from 'msw';
import { vi } from 'vitest';
import { MEGABYTE } from './deviceVideos';
import { linkRow } from './links';
import { network } from './network';
import { server } from './server';
import { syncServer } from './syncServer';

/*
 * The kept videos of Links (spec #235, #267): `/api/links/videos`. An upload goes through
 * `XMLHttpRequest`, faked here so a test holds it halfway; jsdom plays no video, so a test says
 * what the browser's player does with `fireEvent`.
 */

/** A file that begins as an MP4 does, and holds nothing more. */
export function videoFile(name = 'IMG_0001.MOV'): File {
  return new File(['\0\0\0\u0014ftypqt  \0\0\0\0'], name, { type: 'video/quicktime' });
}

interface Upload {
  /** The text fields sent, and the file's name. */
  fields: Record<string, string>;
  /** Tells the app how much has gone out, 0 to 1. */
  progress: (part: number) => void;
  /** The server took it: the video is on its Link, or a new Link, for the next pull. */
  finish: (videoId?: string) => void;
  refuse: (status: number, code: string, params?: Record<string, unknown>) => void;
  /** The connection breaks. */
  lose: () => void;
  aborted: boolean;
}

/** The endpoints for one test; `uploads` are those that have begun, `reads` the videos probed. */
export function videosServer({ maxBytes = 1024 * MEGABYTE } = {}) {
  const uploads: Upload[] = [];
  const reads: string[] = [];
  let failure: { status: number; code: string } | undefined;

  class FakeRequest {
    upload: { onprogress?: (event: { loaded: number; total: number }) => void } = {};
    onload?: () => void;
    onerror?: () => void;
    onabort?: () => void;
    onloadend?: () => void;
    status = 0;
    responseText = '';
    readonly headers = new Map<string, string>();
    private record: Upload | undefined;

    open(method: string, url: URL) {
      if (method !== 'POST' || url.pathname !== '/api/links/videos') {
        throw new Error(`Not an upload of a video: ${method} ${url.pathname}`);
      }
    }
    setRequestHeader(name: string, value: string) {
      this.headers.set(name, value);
    }
    send(form: FormData) {
      if (network.offline) {
        this.onerror?.();
        this.onloadend?.();
        return;
      }
      if (this.headers.get('X-XSRF-TOKEN') === undefined) throw new Error('No CSRF header');
      const fields = Object.fromEntries(
        [...form.entries()].map(([name, value]) => [
          name,
          typeof value === 'string' ? value : value.name,
        ]),
      );
      const answer = (status: number, body: string) => {
        this.status = status;
        this.responseText = body;
        this.onload?.();
        this.onloadend?.();
      };
      this.record = {
        fields,
        aborted: false,
        progress: (part) => this.upload.onprogress?.({ loaded: part * 100, total: 100 }),
        finish: (videoId = 'video-1') => {
          take(fields, videoId);
          answer(201, '');
        },
        refuse: (status, code, params = {}) => {
          answer(status, JSON.stringify({ code, params }));
        },
        lose: () => {
          this.onerror?.();
          this.onloadend?.();
        },
      };
      uploads.push(this.record);
    }
    abort() {
      if (this.record !== undefined) this.record.aborted = true;
      this.onabort?.();
      this.onloadend?.();
    }
  }
  vi.stubGlobal('XMLHttpRequest', FakeRequest);

  server.use(
    http.get('/api/links/videos', () => HttpResponse.json({ maxBytes, downloads: false })),
    http.get('/api/links/videos/:videoId', ({ params, request }) => {
      reads.push(`${String(params.videoId)} ${request.headers.get('Range') ?? 'whole'}`);
      return failure === undefined
        ? new HttpResponse('a', { status: 206, headers: { 'Content-Type': 'video/mp4' } })
        : HttpResponse.json({ code: failure.code, params: {} }, { status: failure.status });
    }),
  );
  return {
    uploads,
    reads,
    /** From now on the server can't give a video. */
    loseVideos() {
      failure = { status: 404, code: 'link.video_not_found' };
    },
  };
}

/**
 * The app with a downloader set up (#268), `on: false` without its key: `asked` are the Links whose
 * video a Member asked for, each being looked for since, `titles` what the server had them called.
 */
export function downloaderServer({ on = true } = {}) {
  const asked: string[] = [];
  const titles: unknown[] = [];
  server.use(
    http.get('/api/links/videos', () =>
      HttpResponse.json({ maxBytes: 500 * MEGABYTE, downloads: on }),
    ),
    http.post<never, { linkId: string }>('/api/links/videos/downloads', async ({ request }) => {
      if (!on) {
        return HttpResponse.json({ code: 'link.downloads_off', params: {} }, { status: 409 });
      }
      const { linkId } = await request.json();
      const row = syncServer.row('link', linkId);
      asked.push(linkId);
      titles.push(row?.title);
      const long = row?.videoState === 'LONG';
      syncServer.change('link', linkId, { videoState: long ? 'DOWNLOADING' : 'CHECKING' });
      return new HttpResponse(null, { status: 204 });
    }),
  );
  return { asked, titles };
}

function take(fields: Record<string, string>, videoId: string) {
  const { linkId = '', folderId } = fields;
  const video = { videoId, videoSize: 48 * MEGABYTE };
  if (folderId === undefined) {
    syncServer.change('link', linkId, video);
    return;
  }
  // Its title and note as sent, `null` for one that wasn't.
  const text = Object.fromEntries(['title', 'note'].map((name) => [name, fields[name] ?? null]));
  const row = linkRow(20, folderId, '', {
    id: linkId,
    address: null,
    ...text,
    ...video,
  });
  syncServer.seed('link', [row]);
}
