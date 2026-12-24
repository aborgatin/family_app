import { api } from '@/shared/api';

/** Has the server read the Link's page again, to keep it; how that goes comes with the sync. */
export function requestKeptPage(linkId: string): Promise<void> {
  return api.post('/api/links/kept-pages', { linkId });
}
