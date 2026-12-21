import { anna, fixtureId } from './fixtures';

/*
 * The «Идеи» fakes (spec #189): `idea` and `idea_comment` rows as the pull sends them.
 */

let ideas = 0;
let comments = 0;

/** An Idea as the pull sends it: Anna's, «Новая», made yesterday unless `fields` say otherwise. */
export function ideaRow(title: string, fields: Record<string, unknown> = {}) {
  ideas += 1;
  return {
    id: fixtureId('idea', ideas),
    authorId: anna.id,
    title,
    details: null as string | null,
    status: 'new',
    createdAt: '2026-12-19T09:00:00Z',
    lastActivityAt: '2026-12-19T09:00:00Z',
    via: null as string | null,
    issueUrl: null as string | null,
    ...fields,
  };
}

/**
 * A comment as the pull sends it: written on 20 December at 10:12 Moscow time unless `fields` say
 * otherwise.
 */
export function commentRow(
  ideaId: string,
  authorId: string,
  text: string,
  fields: Record<string, unknown> = {},
) {
  comments += 1;
  return {
    id: fixtureId('idea_comment', comments),
    ideaId,
    authorId,
    text,
    asksAuthor: false,
    declines: false,
    createdAt: '2026-12-20T07:12:00Z',
    ...fields,
  };
}
