import { http, HttpResponse } from 'msw';
import { anna } from './fixtures';
import { server } from './server';
import { syncServer } from './syncServer';

/*
 * The «Цели и сферы» fakes (spec #151): the Member's `goals_profile` row (the Goals switch) and
 * `PUT /api/goals/switch`, which writes it on the fake sync server as the real one does.
 */

/** Anna's `goals_profile` row as the pull sends it (only the Member's own ever arrives). */
export function goalsProfileRow(enabled: boolean) {
  return { id: '90a15000-0000-4000-8000-000000000001', memberId: anna.id, enabled };
}

/**
 * `PUT /api/goals/switch` answering like the server: the first time on creates the profile, later
 * calls switch it, off with no profile creates nothing. `received` lists the bodies.
 */
export function goalsSwitchServer() {
  const received: unknown[] = [];
  server.use(
    http.put('/api/goals/switch', async ({ request }) => {
      const body = (await request.json()) as { enabled: boolean };
      received.push(body);
      const row = goalsProfileRow(body.enabled);
      if (syncServer.row('goals_profile', row.id) !== undefined) {
        syncServer.change('goals_profile', row.id, { enabled: body.enabled });
      } else if (body.enabled) {
        syncServer.seed('goals_profile', [row]);
      }
      return HttpResponse.json({ enabled: body.enabled });
    }),
  );
  return { received };
}
