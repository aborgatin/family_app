import { http, HttpResponse } from 'msw';
import { anna } from './fixtures';
import { server } from './server';

/**
 * `PATCH /api/members/me` for one test, answering like the server: `member` with each save's body
 * applied, kept across saves. Returns `received`, the bodies in order.
 */
export function profileSaves(member: typeof anna = anna): unknown[] {
  const received: unknown[] = [];
  let current = member;
  server.use(
    http.patch('/api/members/me', async ({ request }) => {
      const body = (await request.json()) as object;
      received.push(body);
      current = { ...current, ...body };
      return HttpResponse.json(current);
    }),
  );
  return received;
}
