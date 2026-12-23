import { resolveObjectURL } from 'node:buffer';
import { http, HttpResponse } from 'msw';
import { fixtureId } from './fixtures';
import { readMultipart } from './multipart';
import { server } from './server';
import { syncServer } from './syncServer';

/*
 * Recipes' covers (spec #218, ticket #253): the server's side of them, and the picture on show. A
 * picture is a short text here (`'borsch'`), since nothing in jsdom looks inside one.
 */

/** The cache that keeps covers on the device. */
export const COVER_CACHE = 'family-app-recipe-covers';

let covers = 0;

/** Where the cover `id` is read from, and kept under. */
export function coverAddress(id: string): string {
  return new URL(`/api/recipes/covers/${id}`, window.location.origin).href;
}

/**
 * The cover endpoints for one test. An upload makes the picture the Recipe's cover on `syncServer`,
 * under a new id, as the server does; `requests` are the ids of the pictures asked for, in order.
 */
export function coversServer() {
  const pictures = new Map<string, string>();
  let uploadFailure: { status: number; code: string } | undefined;
  let held: Promise<void> | undefined;
  const record = {
    uploads: [] as { recipeId: string; picture: string }[],
    requests: [] as string[],
    /** Stores a picture; its cover's id, for a `recipeRow`'s `coverId`. */
    keep(picture: string): string {
      covers += 1;
      const id = fixtureId('c0fe4000', covers);
      pictures.set(id, picture);
      return id;
    },
    failUploadsWith(status: number, code: string) {
      uploadFailure = { status, code };
    },
    /** Reads wait until the returned function is called. */
    holdReads(): () => void {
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
  server.use(
    http.post('/api/recipes/:recipeId/cover', async ({ request, params }) => {
      const file = (await readMultipart(request)).get('file');
      const recipeId = String(params.recipeId);
      if (file === undefined || typeof file === 'string') {
        return HttpResponse.json({ code: 'validation.failed', params: {} }, { status: 400 });
      }
      const picture = new TextDecoder().decode(file.bytes);
      record.uploads.push({ recipeId, picture });
      if (uploadFailure !== undefined) {
        const { code, status } = uploadFailure;
        return HttpResponse.json({ code, params: {} }, { status });
      }
      if (syncServer.row('recipe', recipeId) === undefined) {
        return HttpResponse.json(
          { code: 'recipe.not_found', params: { recipeId } },
          { status: 404 },
        );
      }
      const coverId = record.keep(picture);
      syncServer.change('recipe', recipeId, { coverId });
      return HttpResponse.json({ coverId }, { status: 201 });
    }),
    http.get('/api/recipes/covers/:coverId', async ({ params }) => {
      const coverId = String(params.coverId);
      record.requests.push(coverId);
      await held;
      const picture = pictures.get(coverId);
      return picture === undefined
        ? HttpResponse.json(
            { code: 'recipe.cover_not_found', params: { coverId } },
            { status: 404 },
          )
        : new HttpResponse(picture, { headers: { 'Content-Type': 'image/jpeg' } });
    }),
  );
  return record;
}

/** The picture on show inside `element`: the cover's, `'default'`, or `'none'` while it is read. */
export async function pictureIn(element: HTMLElement): Promise<string> {
  const src = element.querySelector('img')?.src;
  if (src !== undefined) return (await resolveObjectURL(src)?.text()) ?? 'gone';
  return element.querySelector('svg[viewBox="0 0 200 200"]') === null ? 'none' : 'default';
}
