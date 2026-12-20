import type { TFunction } from 'i18next';
import { dayOf, daysFromToday, shortDay, timeOf } from '@/shared/dates';
import type { FamilyMember } from '@/features/members';
import type { IdeaComment } from './useIdeaComments';
import type { Idea } from './useIdeas';

/** How many days before `now`'s day `when` is: 0 today (or later), 1 yesterday. */
function daysAgo(when: Date, now: Date): number {
  return -daysFromToday(dayOf(when), now);
}

/** «сегодня», «вчера», else `farther`. */
function nearDay(t: TFunction, days: number, farther: () => string): string {
  if (days <= 0) return t('ideas.today');
  if (days === 1) return t('ideas.yesterday');
  return farther();
}

/** «сегодня», «вчера», «3 дня назад» within a week, else «12 нояб.». */
export function ideaDay(t: TFunction, at: string, now: Date): string {
  const when = new Date(at);
  const days = daysAgo(when, now);
  return nearDay(t, days, () =>
    days < 7 ? t('ideas.daysAgo', { count: days }) : shortDay(when, now),
  );
}

/** «Анна», or «Анна через Claude» for what an Assistant wrote as her (#197). */
function writer(t: TFunction, member: FamilyMember, via: string | null | undefined): string {
  return via == null
    ? member.displayName
    : t('ideas.through', { name: member.displayName, assistant: via });
}

/**
 * «Анна · вчера», «Анна через Claude · вчера» when an Assistant suggested it: the author's name
 * and the day the Idea was made; a deleted Member's Ideas keep their name. Just the day while the
 * author is not on this device yet.
 */
export function ideaByline(
  t: TFunction,
  idea: Idea,
  members: ReadonlyMap<string, FamilyMember> | undefined,
  now: Date,
): string {
  const day = ideaDay(t, idea.createdAt, now);
  const author = members?.get(idea.authorId);
  return author === undefined ? day : t('ideas.byline', { name: writer(t, author, idea.via), day });
}

/**
 * «Анна · вчера · 2 комментария»: `ideaByline`, then how many comments its Discussion has (nothing
 * when none).
 */
export function ideaRowByline(
  t: TFunction,
  idea: Idea,
  members: ReadonlyMap<string, FamilyMember> | undefined,
  comments: number,
  now: Date,
): string {
  const byline = ideaByline(t, idea, members, now);
  return comments === 0 ? byline : t('ideas.withComments', { byline, count: comments });
}

/**
 * «Анна · сегодня 10:12»: the writer's name, «через Claude» after it when an Assistant wrote it,
 * and when; «вчера 18:40», else «12 нояб. 09:05». Just the time while the writer is not on this
 * device yet.
 */
export function commentByline(
  t: TFunction,
  comment: IdeaComment,
  members: ReadonlyMap<string, FamilyMember> | undefined,
  now: Date,
): string {
  const at = new Date(comment.createdAt);
  const day = nearDay(t, daysAgo(at, now), () => shortDay(at, now));
  const when = t('ideas.commentTime', { day, time: timeOf(at) });
  const member = members?.get(comment.authorId);
  return member === undefined
    ? when
    : t('ideas.byline', { name: writer(t, member, comment.via), day: when });
}

/** The issue's number at the end of its link (`…/issues/123`, `…/pull/123`), if it has one. */
const ISSUE_NUMBER = /\/(?:issues|pull)\/(\d+)\/?$/;

/** «Issue #123» for an issue link, «Issue» for any other `https://` URL. */
export function issueLabel(t: TFunction, url: string): string {
  const number = ISSUE_NUMBER.exec(url)?.[1];
  return number === undefined ? t('ideas.issue') : t('ideas.issueNumber', { number });
}
