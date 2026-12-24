import { http, HttpResponse } from 'msw';

/*
 * The Shortcut keys fakes (#266): `GET` and `POST /api/shortcut-keys` and `DELETE
 * /api/shortcut-keys/:id`. `server.ts` answers with no keys for every test; a test that needs some
 * calls `server.use(...shortcutKeysServer([…]).handlers)`.
 */

export interface ShortcutKeyFixture {
  id: string;
  name: string;
  createdAt: string;
  lastUsedAt: string | null;
}

/** The text of the key a `POST` creates. */
export const NEW_KEY = 'nFx0_vB3qk2C7dW-sYt9eRzLh5uKpA1mGjQ8oXiVbT4';

/** The endpoints, keeping what is created and revoked; `revoked` lists the ids. */
export function shortcutKeysServer(keys: ShortcutKeyFixture[] = []) {
  let current = [...keys];
  const revoked: string[] = [];
  const handlers = [
    http.get('/api/shortcut-keys', () => HttpResponse.json(current)),
    http.post('/api/shortcut-keys', async ({ request }) => {
      const { name } = (await request.json()) as { name: string };
      const created = {
        id: `new-key-${String(current.length)}`,
        name,
        createdAt: new Date().toISOString(),
      };
      current = [{ ...created, lastUsedAt: null }, ...current];
      return HttpResponse.json({ ...created, key: NEW_KEY }, { status: 201 });
    }),
    http.delete('/api/shortcut-keys/:id', ({ params }) => {
      revoked.push(String(params.id));
      current = current.filter((key) => key.id !== params.id);
      return new HttpResponse(null, { status: 204 });
    }),
  ];
  return { handlers, revoked };
}
