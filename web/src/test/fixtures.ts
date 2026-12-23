import { http, HttpResponse } from 'msw';
import { nameBasedId } from '@/shared/sync';

/** The `n`th id of a test's seeded rows of one kind, `<prefix>-0000-4000-8000-<n, 12 digits>`. */
export function fixtureId(prefix: string, n: number): string {
  return `${prefix}-0000-4000-8000-${String(n).padStart(12, '0')}`;
}

/**
 * The `n`th List row of a test as the pull sends it: a Shared list of Anna's, with every field the
 * pull sends at its default; `fields` changes some.
 */
export function listRow(
  n: number,
  name: string,
  kind: 'SHOPPING' | 'TODO' | 'WISH',
  fields: Record<string, unknown> = {},
) {
  return {
    id: fixtureId('1157a000', n),
    name,
    kind,
    visibility: 'SHARED',
    unnamedCategoryPosition: 0,
    ownerId: anna.id,
    childId: null as string | null,
    createdAt: '2026-11-01T10:00:00Z',
    doneHiddenAt: null as string | null,
    keepBoughtInPlace: false,
    ...fields,
  };
}

/** The `n`th Pin row of a test as the pull sends it (only the Member's own ever arrive): `listId` pinned. */
export function pinRow(n: number, listId: string) {
  return { id: fixtureId('919e0000', n), listId };
}

/**
 * A Module choice of Anna's as the pull sends it (#234), under the id every device gives it: what
 * `fields` leaves out she never set.
 */
export function moduleChoiceRow(
  module: string,
  fields: { shown?: boolean | null; position?: number | null },
) {
  return { id: nameBasedId(anna.id, module), module, shown: null, position: null, ...fields };
}

/** Anna's choice about a Home block (#237): a Module choice row, its code `block:` and the block's id. */
export function homeBlockRow(block: string, fields: Parameters<typeof moduleChoiceRow>[1]) {
  return moduleChoiceRow(`block:${block}`, fields);
}

/** The `n`th Category row of a test as the pull sends it, in the List `listId` at `position`. */
export function categoryRow(n: number, listId: string, name: string, position: number) {
  return { id: fixtureId('ca7e0000', n), listId, name, position };
}

/** The `n`th Item history row as the pull sends it, last used on 1 December 2026, in no Category. */
export function itemHistoryRow(
  n: number,
  listId: string,
  name: string,
  fields: Record<string, unknown> = {},
) {
  return {
    id: fixtureId('415e0000', n),
    listId,
    name,
    categoryId: null,
    lastUsedAt: '2026-12-01T10:00:00Z',
    ...fields,
  };
}

/**
 * The `n`th Item row of a test as the pull sends it: open, in no Category, with no Due date,
 * Repeat or Assignee, Boris's, added `n` minutes after 9:00 on 1 November 2026, on the List
 * `listId`; `fields` changes some. `done: true` alone also gives it Boris as done by and a done at.
 */
export function itemRow(
  n: number,
  listId: string,
  text: string,
  fields: Record<string, unknown> = {},
) {
  const done = fields.done === true;
  return {
    id: fixtureId('17e40000', n),
    listId,
    text,
    categoryId: null as string | null,
    description: null as string | null,
    dueDate: null as string | null,
    dueTime: null as string | null,
    repeat: null as string | null,
    assigneeId: null as string | null,
    done,
    doneById: done ? boris.id : (null as string | null),
    doneAt: done ? `2026-11-03T10:00:${String(n % 60).padStart(2, '0')}Z` : (null as string | null),
    typed: true,
    creatorId: boris.id,
    createdAt: `2026-11-01T09:${String(n % 60).padStart(2, '0')}:00Z`,
    ...fields,
  };
}

/** A Member as the API returns it (spec #5, API contract). */
export const anna = {
  id: '6f1c2c1e-0000-4000-8000-000000000001',
  email: 'anna@example.com',
  displayName: 'Анна',
  grammaticalGender: 'FEMININE',
  notificationsEnabled: false,
  developer: false,
  version: 1,
  updatedAt: '2026-11-07T10:00:00Z',
};

/** The second Member. */
export const boris: typeof anna = {
  id: '6f1c2c1e-0000-4000-8000-000000000002',
  email: 'boris@example.com',
  displayName: 'Борис',
  grammaticalGender: 'MASCULINE',
  notificationsEnabled: false,
  developer: false,
  version: 2,
  updatedAt: '2026-11-07T10:05:00Z',
};

/** `GET /api/members` answering with the given Members. */
export function membersHandler(members: (typeof anna)[]) {
  return http.get('/api/members', () => HttpResponse.json(members));
}

/**
 * A Child field as the sync pull returns its fields (`syncServer.seed('child_field', [weight])`):
 * the Default «Вес».
 */
export const weight = {
  id: '7a2d3d2f-0000-4000-8000-000000000001',
  name: 'Вес',
  valueType: 'TEXT',
  position: 1,
};

/** The Default «Рост». */
export const height: typeof weight = {
  id: '7a2d3d2f-0000-4000-8000-000000000002',
  name: 'Рост',
  valueType: 'TEXT',
  position: 2,
};

/** An active Invite as `GET /api/invites` returns it (no `url`). */
export interface InviteFixture {
  id: string;
  createdBy: string;
  createdAt: string;
  expiresAt: string;
}

/** `GET /api/invites` answering with the given active Invites. */
export function invitesHandler(invites: InviteFixture[]) {
  return http.get('/api/invites', () => HttpResponse.json(invites));
}

/**
 * A Child as the sync pull returns its fields (`syncServer.seed('child', [masha])`).
 */
export const masha = {
  id: '0c3e4a52-0000-4000-8000-000000000011',
  name: 'Маша',
  color: 'coral',
  birthday: '2019-04-12' as string | null,
  /** A code from the Avatar set, or `null` (the initial shows). */
  avatar: null as string | null,
};

/** A Child list of Маша's, as the pull sends it: `listRow` with her `childId`. */
export function childListRow(
  n: number,
  name: string,
  kind: 'TODO' | 'WISH',
  fields: Record<string, unknown> = {},
) {
  return listRow(n, name, kind, { childId: masha.id, ...fields });
}

/** A second Child, without a birthday. */
export const petya: typeof masha = {
  id: '0c3e4a52-0000-4000-8000-000000000012',
  name: 'Петя',
  color: 'blue',
  birthday: null,
  avatar: null,
};

/** `GET /api/auth/session` answering with the given state; counts how often it was asked. */
export function sessionHandler(body: { bootstrapRequired: boolean; member: typeof anna | null }) {
  const calls = { count: 0 };
  const handler = http.get('/api/auth/session', () => {
    calls.count += 1;
    return HttpResponse.json(body);
  });
  return { handler, calls };
}

/** An id the client made (S3): a random UUID. */
export const UUID_V4 = /^[0-9a-f]{8}-[0-9a-f]{4}-4[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$/;
