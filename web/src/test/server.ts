import { http, HttpResponse } from 'msw';
import { setupServer } from 'msw/node';
import { assistantsServer } from './assistants';
import { shortcutKeysServer } from './shortcutKeys';
import { syncServer } from './syncServer';

/**
 * MSW server shared by all tests. It always answers the sync API with the fake `syncServer`
 * (empty unless a test seeds it), Settings «Ассистенты» with no connections, no Shortcut keys,
 * no downloader (`downloaderServer` in `./linkVideos` sets one up), and no trial of articles
 * (`keepsArticles` in `./links` turns it on);
 * tests add the other handlers they need with `server.use(...)`.
 */
export const server = setupServer(
  ...syncServer.handlers,
  ...assistantsServer().handlers,
  ...shortcutKeysServer().handlers,
  http.get('/api/links/videos', () => HttpResponse.json({ maxBytes: 2 ** 30, downloads: false })),
  http.get('/api/links/kept-pages', () => HttpResponse.json({ articles: false })),
);
