import { http, HttpResponse } from 'msw';
import type { Assistant, AssistantAction, Connection } from '@/features/assistants';

/*
 * The Settings «Ассистенты» fakes (spec #167, tickets #172 and #174): `GET /api/assistants` (the
 * MCP address, the Member's connected Assistants and whether their actions log has a row), `DELETE
 * /api/assistants/connections/:assistant`, and `GET /api/assistants/actions?page=N` (the log, 50
 * rows a page, newest first as given). `server.ts` answers with no connections and an empty log for
 * every test; a test that needs some calls `server.use(...assistantsServer(…).handlers)`.
 */

/** Rows per page of the actions log, as the server sends them. */
const ACTIONS_PAGE = 50;

export const MCP_ADDRESS = 'https://family.example.com/mcp';

export type ConnectionFixture = Connection;
export type ActionFixture = AssistantAction;

/** The endpoints, keeping the connections a disconnect removes; `disconnected` lists the codes. */
export function assistantsServer(
  connections: ConnectionFixture[] = [],
  actions: ActionFixture[] = [],
) {
  let current = [...connections];
  const disconnected: Assistant[] = [];
  const csrf: (string | null)[] = [];
  const handlers = [
    http.get('/api/assistants', () =>
      HttpResponse.json({
        address: MCP_ADDRESS,
        connections: current,
        hasActions: actions.length > 0,
      }),
    ),
    http.get('/api/assistants/actions', ({ request }) => {
      const page = Number(new URL(request.url).searchParams.get('page') ?? '0');
      const from = page * ACTIONS_PAGE;
      return HttpResponse.json({
        actions: actions.slice(from, from + ACTIONS_PAGE),
        more: actions.length > from + ACTIONS_PAGE,
      });
    }),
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
