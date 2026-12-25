import { api } from '@/shared/api';

/** Has the server read the Link's page, or read it again, to keep it; how that goes comes with the sync. */
export function requestKeptPage(linkId: string): Promise<void> {
  return api.post('/api/links/kept-pages', { linkId });
}

/** Whether the server keeps articles too, when a Member asks («Сохранить текст»): a trial (#319). */
export async function keepsArticles(): Promise<boolean> {
  return (await api.get<{ articles?: boolean }>('/api/links/kept-pages')).articles === true;
}

/** Where a picture of a Kept page, or a video's cover, is read from; absolute, as it is kept under. */
export function postPictureUrl(pictureId: string): string {
  return new URL(
    `/api/links/kept-pages/pictures/${encodeURIComponent(pictureId)}`,
    window.location.origin,
  ).href;
}
