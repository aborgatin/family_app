import { http, HttpResponse } from 'msw';
import type { Assistant, Connection } from '@/features/assistants';

/*
 * The Settings «Ассистенты» fakes (spec #167, ticket #172): `GET /api/assistants` (the MCP address
 * and the Member's connected Assistants) and `DELETE /api/assistants/connections/:assistant`.
 * `server.ts` answers with no connections for every test; a test that needs some calls
 * `server.use(...assistantsServer(…).handlers)`.
 */

export const MCP_ADDRESS = 'https://family.example.com/mcp';

export type ConnectionFixture = Connection;

/** The endpoints, keeping the connections a disconnect removes; `disconnected` lists the codes. */
export function assistantsServer(connections: ConnectionFixture[] = []) {
  let current = [...connections];
  const disconnected: Assistant[] = [];
  const csrf: (string | null)[] = [];
  const handlers = [
    http.get('/api/assistants', () =>
      HttpResponse.json({ address: MCP_ADDRESS, connections: current }),
    ),
    http.delete('/api/assistants/connections/:assistant', ({ params, request }) => {
      const assistant = String(params.assistant) as Assistant;
      disconnected.push(assistant);
      csrf.push(request.headers.get('X-XSRF-TOKEN'));
      current = current.filter((connection) => connection.assistant !== assistant);
      return new HttpResponse(null, { status: 204 });
    }),
  ];
  return { handlers, disconnected, csrf };
}
