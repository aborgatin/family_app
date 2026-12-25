import { resolveObjectURL } from 'node:buffer';
import { http, HttpResponse } from 'msw';
import { fakeCaches } from './cacheStorage';
import { server } from './server';

/*
 * The pictures of Links' Kept pages (spec #305): the server's side of them, which are on show and
 * which are kept on the device. A picture is a short text here, its own id, since nothing in jsdom
 * looks inside one.
 */

/** The cache that keeps the pictures a Member has seen. */
export const POST_PICTURE_CACHE = 'family-app-post-pictures';

const PATH = '/api/links/kept-pages/pictures/';

/** Answers every picture with its id. `requests` are the ids asked for, in order. */
export function postPicturesServer() {
  const requests: string[] = [];
  let failure: number | undefined;
  let held: Promise<void> | undefined;
  server.use(
    http.get(`${PATH}:pictureId`, async ({ params }) => {
      const pictureId = String(params.pictureId);
      requests.push(pictureId);
      const status = failure;
      await held;
      return status === undefined
        ? new HttpResponse(pictureId, { headers: { 'Content-Type': 'image/jpeg' } })
        : HttpResponse.json({ code: 'link.picture_not_found', params: {} }, { status });
    }),
  );
  return {
    requests,
    failWith(status: number) {
      failure = status;
    },
    work() {
      failure = undefined;
    },
    /** The server holds back every picture until the returned function is called. */
    hold(): () => void {
      let release = () => {};
      held = new Promise((resolve) => {
        release = resolve;
      });
      return () => {
        held = undefined;
        release();
      };
    },
  };
}

/** The ids of the pictures on show in `element`, in order; those still on their way aren't. */
export async function picturesIn(element: Element): Promise<string[]> {
  return Promise.all(
    [...element.querySelectorAll('img')].map(
      async ({ src }) => (await resolveObjectURL(src)?.text()) ?? 'gone',
    ),
  );
}

/** The ids of the pictures kept on the device, sorted. */
export function keptPostPictures(): string[] {
  return fakeCaches
    .urls(POST_PICTURE_CACHE)
    .map((url) => new URL(url).pathname.replace(PATH, ''))
    .sort();
}
