import { useCallback } from 'react';
import { byId, upsertRow, useSyncedRows } from '@/shared/sync';

/** Where an Idea is: «Новая», «Обсуждаем», «В работе», «Готово» or «Не будем». */
export type IdeaStatus = 'new' | 'discussing' | 'in_progress' | 'done' | 'declined';

/** An Idea (GLOSSARY): a Member's suggestion for the app, seen by every Member. */
export interface Idea {
  id: string;
  authorId: string;
  title: string;
  details: string | null;
  status: IdeaStatus;
  /** Set by the server; until the pull brings it, the moment this device made the Idea. */
  createdAt: string;
  /** Orders the list, newest first; set by the server like `createdAt`. */
  lastActivityAt: string;
  /** The Assistant it was suggested through («Claude»); none from a device (#197). */
  via?: string | null;
  /** Its issue link, an `https://` URL an Assistant sets (#197); none until then. */
  issueUrl?: string | null;
}

/** The statuses a Member moves an Idea to; «Не будем» only by declining it with a reason (#192). */
export type IdeaStep = Exclude<IdeaStatus, 'declined'>;

/** The list's segments: «Новые», «В работе» (discussed or being built), «Закрытые». */
export type IdeaSegment = 'new' | 'active' | 'closed';

/**
 * What each status means on the screens: the list's segment, whether its rows carry the status as
 * a `Badge` («Обсуждаем», «Не будем»; the segment already says the rest).
 */
const STATUSES: Record<IdeaStatus, { segment: IdeaSegment; badge: boolean }> = {
  new: { segment: 'new', badge: false },
  discussing: { segment: 'active', badge: true },
  in_progress: { segment: 'active', badge: false },
  done: { segment: 'closed', badge: false },
  declined: { segment: 'closed', badge: true },
};

/** The segment of the list an Idea is in. */
export function segmentOf(idea: Idea): IdeaSegment {
  return STATUSES[idea.status].segment;
}

/** Whether the Idea's row in the list shows its status as a `Badge`. */
export function hasStatusBadge(idea: Idea): boolean {
  return STATUSES[idea.status].badge;
}

/** The status steps of an Idea: «Готово» last, or «Не будем» in its place once declined. */
export function stepsOf(idea: Idea): readonly IdeaStatus[] {
  return ['new', 'discussing', 'in_progress', idea.status === 'declined' ? 'declined' : 'done'];
}

/** Newest activity first, ties broken by id. */
function inOrder(ideas: Idea[]): Idea[] {
  return [...ideas].sort((a, b) => b.lastActivityAt.localeCompare(a.lastActivityAt) || byId(a, b));
}

/** A new Idea's id, made on the device (S3) once when its sheet opens. */
export function newIdeaId(): string {
  return crypto.randomUUID();
}

/** Trimmed; blank is none. */
function detailsOrNone(details: string): string | null {
  const trimmed = details.trim();
  return trimmed === '' ? null : trimmed;
}

/**
 * Every Idea and every change to them: the Ideas' only data access. It reads the local store and
 * writes through the Outbox (S4), so it works the same offline. Any Member moves an Idea's status;
 * only the author fixes or deletes an Idea, and only while it is «Новая» (`canChange`); the server
 * holds the same rules.
 */
export function useIdeas() {
  const { load, save, remove: removeRow } = useSyncedRows<Idea>('idea', inOrder);

  /**
   * Suggests an Idea as `authorId`, with an id from `newIdeaId()`: the title trimmed, blank
   * details none. Until the pull brings the server's copy, it was made now.
   */
  const add = useCallback(async (id: string, authorId: string, title: string, details: string) => {
    const saved = detailsOrNone(details);
    const now = new Date().toISOString();
    await upsertRow(
      'idea',
      id,
      { authorId, title: title.trim(), ...(saved !== null && { details: saved }), status: 'new' },
      { createdAt: now, lastActivityAt: now },
    );
  }, []);

  /** Sets the title, trimmed; resolves with the title as saved. */
  const retitle = useCallback(
    async (idea: Idea, title: string): Promise<string> => {
      const trimmed = title.trim();
      await save(idea.id, { title: trimmed });
      return trimmed;
    },
    [save],
  );

  /** Sets the details, trimmed; blank clears them. Resolves with the details as saved. */
  const describe = useCallback(
    async (idea: Idea, details: string): Promise<string> => {
      const saved = detailsOrNone(details);
      await save(idea.id, { details: saved });
      return saved ?? '';
    },
    [save],
  );

  /**
   * Moves the Idea to `status`, any Member. It is the Idea's latest activity: here at once, the
   * server's moment once the pull brings it.
   */
  const move = useCallback(async (idea: Idea, status: IdeaStep) => {
    await upsertRow('idea', idea.id, { status }, { lastActivityAt: new Date().toISOString() });
  }, []);

  const remove = useCallback((idea: Idea) => removeRow(idea.id), [removeRow]);

  return { load, add, retitle, describe, move, remove };
}

/** Whether `memberId` may fix or delete the Idea: its author, while it is «Новая». */
export function canChange(idea: Idea, memberId: string | undefined): boolean {
  return idea.authorId === memberId && idea.status === 'new';
}
