import { api } from '@/shared/api';

/*
 * The pictures of covers (spec #218, ticket #253): not part of sync, so uploading and fetching one
 * need a connection. Which cover a Recipe has (`coverId`) comes with the Recipe.
 */

/** Where a cover's picture is read from (and the address it is kept under on the device). */
export function coverUrl(coverId: string): string {
  return new URL(`/api/recipes/covers/${encodeURIComponent(coverId)}`, window.location.origin).href;
}

/** Makes the photo the Recipe's cover; the server makes it small, and names it on the Recipe. */
export async function uploadCover(recipeId: string, photo: File): Promise<void> {
  const form = new FormData();
  form.append('file', photo);
  await api.postForm(`/api/recipes/${encodeURIComponent(recipeId)}/cover`, form);
}

/** Downloads a cover's picture: the whole response, to keep on the device. */
export function downloadCover(coverId: string): Promise<Response> {
  return api.file(coverUrl(coverId));
}
