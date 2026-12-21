import { useCallback } from 'react';
import { byId, upsertRow, useSyncedRows } from '@/shared/sync';
import type { Idea } from './useIdeas';

/** A comment of an Idea's Discussion «Обсуждение» (GLOSSARY): never changed once written. */
export interface IdeaComment {
  id: string;
  ideaId: string;
  authorId: string;
  text: string;
  /** A Question to the author, from another Member. */
  asksAuthor: boolean;
  /** The reason the Idea is declined: the server sets «Не будем» after it. */
  declines: boolean;
  /** Set by the server; until the pull brings it, the moment this device wrote it. */
  createdAt: string;
  /** The Assistant it was written through («Claude»); none from a device (#197). */
  via?: string | null;
}

/** Oldest first, ties broken by id. */
function inOrder(comments: IdeaComment[]): IdeaComment[] {
  return [...comments].sort((a, b) => a.createdAt.localeCompare(b.createdAt) || byId(a, b));
}

/** Each Idea's Discussion by the Idea's id, oldest first, from every comment (oldest first). */
export function discussionsByIdea(
  comments: readonly IdeaComment[],
): ReadonlyMap<string, readonly IdeaComment[]> {
  const byIdea = new Map<string, IdeaComment[]>();
  for (const comment of comments) {
    const discussion = byIdea.get(comment.ideaId);
    if (discussion === undefined) byIdea.set(comment.ideaId, [comment]);
    else discussion.push(comment);
  }
  return byIdea;
}

/** A new comment's id. */
export function newIdeaCommentId(): string {
  return crypto.randomUUID();
}

/**
 * The Question to the author the Idea is awaiting an answer to: its latest question, while its
 * author has written nothing after it; `undefined` when none. Computed, never stored.
 */
export function awaitedQuestion(
  idea: Idea,
  discussion: readonly IdeaComment[],
): IdeaComment | undefined {
  for (let index = discussion.length - 1; index >= 0; index -= 1) {
    const comment = discussion[index];
    if (comment === undefined || comment.authorId === idea.authorId) return undefined;
    if (comment.asksAuthor) return comment;
  }
  return undefined;
}

/** Whether the Idea is awaiting its author's answer (`awaitedQuestion`). */
export function isAwaitingAnswer(idea: Idea, discussion: readonly IdeaComment[]): boolean {
  return awaitedQuestion(idea, discussion) !== undefined;
}

/** Whether `memberId` may ask the Idea's author a question: anyone but the author. */
export function canAskAuthor(idea: Idea, memberId: string | undefined): boolean {
  return memberId !== undefined && idea.authorId !== memberId;
}

/**
 * Every comment of every Idea, and writing one: the Discussions' only data access. It reads the
 * local store and writes through the Outbox (S4), so a comment written offline is sent later.
 * Comments are never changed or deleted.
 */
export function useIdeaComments() {
  const { load } = useSyncedRows<IdeaComment>('idea_comment', inOrder);

  /** Writes `text` (trimmed) on the Idea as `authorId`; a question to its author when `asksAuthor`. */
  const comment = useCallback(
    async (idea: Idea, authorId: string, text: string, asksAuthor: boolean) => {
      await write(idea, authorId, text, { asksAuthor, declines: false });
    },
    [],
  );

  /**
   * Declines the Idea with `reason`: only a comment that declines it, never a status (the server
   * sets «Не будем» after the comment; the pull brings it).
   */
  const decline = useCallback(async (idea: Idea, authorId: string, reason: string) => {
    await write(idea, authorId, reason, { asksAuthor: false, declines: true });
  }, []);

  return { load, comment, decline };
}

async function write(
  idea: Idea,
  authorId: string,
  text: string,
  flags: { asksAuthor: boolean; declines: boolean },
) {
  await upsertRow(
    'idea_comment',
    newIdeaCommentId(),
    { ideaId: idea.id, authorId, text: text.trim(), ...flags },
    { createdAt: new Date().toISOString() },
  );
}
